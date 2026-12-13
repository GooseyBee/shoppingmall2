package com.shoppingmall.member.web;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.member.domain.MemberVerification;
import com.shoppingmall.member.service.SignupService;
import com.shoppingmall.member.service.VerificationService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 회원가입 순서: 약관 보기 → 아이디 확인 → 휴대전화 인증(보내기·확인) → 가입 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SignupController {

    private final SignupService signup;
    private final VerificationService verification;

    public record TermsView(long termsId, String type, int version, String title, String content, boolean required,
                            LocalDateTime effectiveAt) {
    }

    public record SendRequest(String purpose, String mobilePhone) {
    }

    public record ConfirmRequest(String code) {
    }

    @GetMapping("/terms/join")
    public List<TermsView> joinTerms() {
        return signup.joinTerms().stream()
                .sorted((a, b) -> SignupService.JOIN_TERMS.indexOf(a.getTermsTypeCode()) - SignupService.JOIN_TERMS.indexOf(b.getTermsTypeCode()))
                .map(t -> new TermsView(t.getTermsId(), t.getTermsTypeCode(), t.getTermsVersion(), t.getTermsTitle(),
                        t.getTermsContent(), t.getRequired(), t.getEffectiveAt()))
                .toList();
    }

    @GetMapping("/members/login-id-available")
    public Map<String, Object> loginIdAvailable(@RequestParam String loginId) {
        return Map.of("loginId", loginId, "available", signup.loginIdAvailable(loginId));
    }

    /** 가입(JOIN)은 로그인 없이, 번호 변경(CHANGE_CONTACT)은 로그인해야 보낼 수 있다 */
    @PostMapping("/verifications")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> send(@RequestBody SendRequest r, HttpServletRequest req) {
        Long memberId = null;
        if (VerificationService.CHANGE_CONTACT.equals(r.purpose())) memberId = LoginSession.requireMemberId(req);
        else if (!VerificationService.JOIN.equals(r.purpose()))
            throw com.shoppingmall.common.web.ApiException.badRequest("INVALID_PURPOSE", "인증 목적은 JOIN 또는 CHANGE_CONTACT입니다");
        MemberVerification v = verification.send(r.purpose(), r.mobilePhone(), memberId);
        return Map.of("verificationId", v.getMemberVerificationId(), "expiresAt", v.getExpiresAt());
    }

    @PostMapping("/verifications/{id}/confirm")
    public Map<String, Object> confirm(@PathVariable long id, @RequestBody ConfirmRequest r) {
        verification.confirm(id, r.code());
        return Map.of("verificationId", id, "verified", true);
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> signup(@RequestBody SignupService.SignupCommand c) {
        return Map.of("memberId", signup.signup(c));
    }
}
