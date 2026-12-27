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

    /** 로그인 요청: 아이디와 비밀번호 */
    public record LoginRequest(String loginId, String password) {
    }

    /** 2단계 인증 요청: 인증 앱의 6자리 번호 */
    public record CodeRequest(String code) {
    }

    /** 비밀번호 변경 요청: 새 비밀번호 */
    public record PasswordRequest(String newPassword) {
    }

    /** 아이디·비밀번호로 로그인하고 다음 할 일(next)을 돌려준다 */
    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest r, HttpServletRequest req) {
        return Map.of("next", auth.login(r.loginId(), r.password(), req));
    }

    /** 2단계 인증을 처음 등록할 때 인증 앱에 넣을 비밀값과 QR 그림을 돌려준다 */
    @GetMapping("/two-factor/setup")
    public Map<String, String> setup(HttpServletRequest req) {
        return auth.setup(req);
    }

    /** 2단계 인증 번호를 확인하고 다음 할 일(next)을 돌려준다 */
    @PostMapping("/two-factor")
    public Map<String, Object> twoFactor(@RequestBody CodeRequest r, HttpServletRequest req) {
        return Map.of("next", auth.twoFactor(r.code(), req));
    }

    /** 첫 로그인 때 비밀번호를 바꾸고 다음 할 일(next)을 돌려준다 */
    @PostMapping("/password")
    public Map<String, Object> password(@RequestBody PasswordRequest r, HttpServletRequest req) {
        return Map.of("next", auth.changePassword(r.newPassword(), req));
    }

    /** 로그아웃하고 세션을 버린다 */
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
                "full", a.full(), "permissions", a.permissions(), "roles", auth.roleCodes(a.adminId()));
    }
}
