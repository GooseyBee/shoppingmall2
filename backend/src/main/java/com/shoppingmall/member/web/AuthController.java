package com.shoppingmall.member.web;

import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.CartService;
import com.shoppingmall.order.web.GuestCartCookie;
import com.shoppingmall.member.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 로그인·로그아웃. 로그인에 성공하면 세션 쿠키(JSESSIONID)가 생긴다 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;
    private final CartService cart;

    /** 로그인 요청: 아이디와 비밀번호 */
    public record LoginRequest(String loginId, String password) {
    }

    /** POST /api/auth/login: 아이디 로그인. 성공하면 세션을 만들고, 비회원 장바구니가 있으면 회원 장바구니에 합친다 */
    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest r, HttpServletRequest req, HttpServletResponse res) {
        long id = auth.login(r.loginId(), r.password(), req.getRemoteAddr(), req.getHeader("User-Agent"));
        LoginSession.login(req, id);
        // 비회원 장바구니를 회원 장바구니에 합치고 비회원 쿠키는 지움(주문 조건 9)
        String guestCart = GuestCartCookie.read(req);
        if (guestCart != null) {
            cart.mergeOnLogin(id, guestCart);
            GuestCartCookie.clear(res);
        }
        return Map.of("memberId", id);
    }

    /** POST /api/auth/logout: 로그아웃(세션을 끝낸다) */
    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest req) {
        LoginSession.logout(req);
        return Map.of("loggedOut", true);
    }
}
