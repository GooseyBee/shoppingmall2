package com.shoppingmall.member.web;

import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.member.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 로그인·로그아웃. 로그인에 성공하면 세션 쿠키(JSESSIONID)가 생긴다 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;

    public record LoginRequest(String loginId, String password) {
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest r, HttpServletRequest req) {
        long id = auth.login(r.loginId(), r.password(), req.getRemoteAddr(), req.getHeader("User-Agent"));
        LoginSession.login(req, id);
        return Map.of("memberId", id);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest req) {
        LoginSession.logout(req);
        return Map.of("loggedOut", true);
    }
}
