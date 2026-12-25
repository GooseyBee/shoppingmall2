package com.shoppingmall.admin;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.shoppingmall.admin.web.AdminAuthController;
import com.shoppingmall.common.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 관리자 주소(/admin, /api/admin)의 공통 규칙: 허용 IP(ADM-06), 권한을 안 적은 API 막기, 보안 머리글 */
@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final Set<InetAddress> allowed;

    /** 설정 admin.allowed-ips(쉼표로 나눈 IP 목록)를 읽어 허용 IP 묶음을 만든다. 비어 있으면 모든 IP 허용 */
    public AdminWebConfig(@Value("${admin.allowed-ips}") String ips) {
        this.allowed = Arrays.stream(ips.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(AdminWebConfig::ip).collect(Collectors.toSet());
    }

    /** IP 주소 글 하나를 InetAddress로 바꾼다. IP가 아닌 글(도메인 등)이면 서버를 켜지 않도록 오류 */
    private static InetAddress ip(String s) {
        if (!s.matches("[0-9.]+|[0-9a-fA-F:.]*:[0-9a-fA-F:.]*")) throw new IllegalStateException("ADMIN_ALLOWED_IPS에는 IP 주소만 적으세요: " + s);
        try {
            return InetAddress.getByName(s);
        } catch (UnknownHostException e) {
            throw new IllegalStateException("ADMIN_ALLOWED_IPS의 주소가 올바르지 않습니다: " + s, e);
        }
    }

    /** 접속한 IP가 허용 목록에 있으면 true(목록이 비었으면 늘 true) */
    boolean ipAllowed(String remote) {
        return allowed.isEmpty() || allowed.contains(ip(remote));
    }

    /** @AdminApi가 붙은 메서드를 AdminGate로 감싼다 */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static DefaultPointcutAdvisor adminApiAdvisor(ObjectProvider<AdminGate> gate) {
        MethodInterceptor around = call -> {
            AdminApi api = AnnotationUtils.findAnnotation(call.getMethod(), AdminApi.class);
            HttpServletRequest req = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
            return gate.getObject().run(api, req, () -> {
                try {
                    return call.proceed();
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Throwable e) {
                    throw new IllegalStateException(e);
                }
            });
        };
        return new DefaultPointcutAdvisor(AnnotationMatchingPointcut.forMethodAnnotation(AdminApi.class), around);
    }

    /** 관리자 주소에 들어오는 요청마다 허용 IP 확인, 보안 머리글 붙이기, @AdminApi 빠진 API 막기를 하는 검사기를 단다 */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            /** 요청마다 실행: 허용 안 된 IP면 403, 캐시 금지·CSP 등 머리글을 붙이고, /api/admin인데 @AdminApi가 없으면 오류 */
            @Override
            public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
                if (!ipAllowed(req.getRemoteAddr()))
                    throw new ApiException(HttpStatus.FORBIDDEN, "IP_NOT_ALLOWED", "이곳에서는 관리자 화면에 들어올 수 없습니다");
                res.setHeader("Cache-Control", "no-store");
                res.setHeader("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; frame-ancestors 'none'");
                res.setHeader("X-Content-Type-Options", "nosniff");
                if (handler instanceof HandlerMethod m && !m.hasMethodAnnotation(AdminApi.class)
                        && m.getBeanType() != AdminAuthController.class
                        && m.getBeanType() != com.shoppingmall.agent.AdminAgentController.class   // 도구마다 AdminGate를 지남(오래 걸리는 대화를 한 트랜잭션으로 묶지 않으려고) ◆
                        && req.getRequestURI().startsWith("/api/admin"))
                    throw new IllegalStateException("관리자 API에 @AdminApi가 없습니다: " + m);
                return true;
            }
        }).addPathPatterns("/admin", "/admin/**", "/api/admin/**");
    }

    /** /admin, /admin/ 으로 들어오면 관리자 로그인 화면으로 보낸다 */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/admin", "/admin/login.html");
        registry.addRedirectViewController("/admin/", "/admin/login.html");
    }
}
