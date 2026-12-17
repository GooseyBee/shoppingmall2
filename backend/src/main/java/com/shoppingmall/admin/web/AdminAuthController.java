package com.shoppingmall.admin.web;

import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.admin.service.AdminAuthService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 관리자 로그인 화면(화면 1). 응답의 next가 다음에 보여 줄 칸: SETUP_TWO_FACTOR, TWO_FACTOR, CHANGE_PASSWORD, DONE */
@RestController
@RequestMapping("/api/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService auth;

    public record LoginRequest(String loginId, String password) {
    }

    public record CodeRequest(String code) {
    }

    public record PasswordRequest(String newPassword) {
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest r, HttpServletRequest req) {
        return Map.of("next", auth.login(r.loginId(), r.password(), req));
    }

    @GetMapping("/two-factor/setup")
    public Map<String, String> setup(HttpServletRequest req) {
        return auth.setup(req);
    }

    @PostMapping("/two-factor")
    public Map<String, Object> twoFactor(@RequestBody CodeRequest r, HttpServletRequest req) {
        return Map.of("next", auth.twoFactor(r.code(), req));
    }

    @PostMapping("/password")
    public Map<String, Object> password(@RequestBody PasswordRequest r, HttpServletRequest req) {
        return Map.of("next", auth.changePassword(r.newPassword(), req));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest req) {
        auth.logout(req);
        return Map.of("loggedOut", true);
    }

    /** 화면 위쪽의 이름·역할과 볼 수 있는 메뉴 */
    @GetMapping("/me")
    public Map<String, Object> me(HttpServletRequest req) {
        AdminPrincipal a = auth.require(req);
        return Map.of("adminId", a.adminId(), "loginId", a.loginId(), "name", a.name(), "roleName", a.roleName(),
                "full", a.full(), "permissions", a.permissions());
    }
}
