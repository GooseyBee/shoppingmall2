package com.shoppingmall.common.web;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * CSRF 2단계(설계창 보안 점검 2026-12-23 제안 ◆). 1단계는 세션 쿠키 SameSite=Lax.
 * 바꾸는 요청(POST·PUT·PATCH·DELETE)에 브라우저가 붙이는 Origin(없으면 Referer)이 우리 주소(Host)와 다르면 거절한다.
 * OWASP CSRF Cheat Sheet의 'Verifying Origin With Standard Headers' 방법.
 * 두 머리글이 모두 없으면 브라우저가 아닌 요청(시험·서버끼리)이라 통과시킨다(쿠키를 자동으로 싣는 건 브라우저뿐).
 * 토스 웹훅은 토스 서버가 보내므로 빼고, 대신 토스에 다시 조회해 확인한다(PaymentService).
 * 앞단 프록시를 두면 Host가 바뀔 수 있으니 server.forward-headers-strategy와 함께 볼 것(운영 체크리스트)
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SameOriginCheck extends OncePerRequestFilter {

    private static final Set<String> CHANGES = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> EXEMPT = Set.of("/api/payments/toss/webhook");

    /** 검사를 건너뛸 요청: 바꾸는 요청이 아니거나, /api/ 밖이거나, 토스 웹훅이면 true */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return !CHANGES.contains(req.getMethod()) || !req.getRequestURI().startsWith("/api/") || EXEMPT.contains(req.getRequestURI());
    }

    /** Origin(없으면 Referer)이 우리 Host와 다르면 403 CROSS_SITE_REQUEST로 거절하고, 같거나 둘 다 없으면 다음으로 넘긴다 */
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String from = req.getHeader("Origin");
        if (from == null || from.isBlank()) from = req.getHeader("Referer");
        if (from != null && !from.isBlank() && !sameHost(from, host(req))) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN);
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write("{\"code\":\"CROSS_SITE_REQUEST\",\"message\":\"다른 사이트에서 보낸 요청은 받지 않습니다\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    /** Host 머리글, 없으면 서버 이름:포트 */
    private static String host(HttpServletRequest req) {
        String h = req.getHeader("Host");
        if (h != null && !h.isBlank()) return h;
        int port = req.getServerPort();
        return port == 80 || port == 443 ? req.getServerName() : req.getServerName() + ":" + port;
    }

    /** 주소(url)의 호스트:포트가 우리 host와 같으면 true. 포트가 없으면 http 80·https 443으로 보고 비교한다 */
    static boolean sameHost(String url, String host) {
        if (host == null) return false;
        try {
            URI u = URI.create(url.trim());
            if (u.getHost() == null) return false;   // Origin: null(샌드박스 틀 등)도 거절
            String h = u.getPort() < 0 ? u.getHost() : u.getHost() + ":" + u.getPort();
            return h.equalsIgnoreCase(host) || (u.getPort() < 0 && host.equalsIgnoreCase(u.getHost() + ":" + ("https".equals(u.getScheme()) ? 443 : 80)));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
