package com.shoppingmall.member.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.shoppingmall.common.web.LoginSession;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인한 채로 관리자가 정지하거나 탈퇴 처리된 회원은 다음 요청에서 로그아웃(회원상태 SUSPENDED = 로그인 불가, 5-17 ◆).
 * 세션에는 회원번호만 있어서(LoginSession) 요청마다 상태를 한 번 읽는다. 관리자 주소는 건드리지 않음.
 */
@Configuration
public class MemberStatusCheck implements WebMvcConfigurer, HandlerInterceptor {

    private final JdbcTemplate jdbc;

    public MemberStatusCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**").excludePathPatterns("/api/admin/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        Long id = LoginSession.memberIdOrNull(req);
        if (id == null) return true;
        String status = jdbc.query("SELECT member_status_code FROM member WHERE member_id = ?", (rs, i) -> rs.getString(1), id)
                .stream().findFirst().orElse(null);
        if (!"ACTIVE".equals(status)) LoginSession.logout(req);   // 다음 처리는 비회원으로(로그인이 필요한 곳은 LOGIN_REQUIRED)
        return true;
    }
}
