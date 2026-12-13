package com.shoppingmall.common.web;

import org.springframework.http.HttpStatus;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** 로그인 상태는 서버 세션에 회원번호 하나만 둔다. 브라우저에는 세션 쿠키(JSESSIONID, HttpOnly)만 간다 */
public final class LoginSession {

    private static final String MEMBER_ID = "LOGIN_MEMBER_ID";

    private LoginSession() {
    }

    public static void login(HttpServletRequest req, long memberId) {
        req.getSession(true);
        req.changeSessionId();   // 로그인 전 세션 번호를 그대로 쓰지 않음(세션 고정 공격 방지)
        req.getSession().setAttribute(MEMBER_ID, memberId);
    }

    public static void logout(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        if (s != null) s.invalidate();
    }

    public static long requireMemberId(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object id = s == null ? null : s.getAttribute(MEMBER_ID);
        if (id == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "로그인이 필요합니다");
        return (Long) id;
    }

    /** 로그인했으면 회원번호, 아니면 null(비회원도 쓰는 장바구니·주문) */
    public static Long memberIdOrNull(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object id = s == null ? null : s.getAttribute(MEMBER_ID);
        return id == null ? null : (Long) id;
    }
}
