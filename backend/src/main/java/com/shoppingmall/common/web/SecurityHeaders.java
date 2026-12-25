package com.shoppingmall.common.web;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 모든 응답에 붙이는 보안 머리글(6단계 2 공격 흉내, 2026-12-23 ◆). 그전에는 관리자 화면에만 있었음.
 * - nosniff: 브라우저가 파일 종류를 짐작하지 않음(올린 이미지가 HTML로 실행되지 않게)
 * - Referrer-Policy: 다른 사이트로 갈 때 우리 주소의 경로·검색어를 넘기지 않음
 * - CSP frame-ancestors: 다른 사이트가 우리 화면을 틀(iframe) 안에 숨겨 누르게 하는 공격(클릭재킹)을 막음
 * 손님 화면은 토스 결제창·카카오 주소 찾기가 바깥 스크립트를 여러 주소에서 불러서, 스크립트 출처까지 막는 CSP는 아직 넣지 않음(카드 결제를 끝까지 확인할 수 없어서).
 * 대신 서버 글은 화면에 글자로만 넣음(innerHTML을 쓰지 않음). 관리자 화면은 AdminWebConfig가 더 좁은 CSP로 덮어씀.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeaders extends OncePerRequestFilter {

    static final String SHOP_CSP = "frame-ancestors 'self'; object-src 'none'; base-uri 'self'";

    /** 요청마다 nosniff·Referrer-Policy·CSP 머리글을 붙이고 다음으로 넘긴다 */
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        res.setHeader("Content-Security-Policy", SHOP_CSP);
        chain.doFilter(req, res);
    }
}
