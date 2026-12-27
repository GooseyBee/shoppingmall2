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
    private final com.shoppingmall.member.service.MemberService members;
    private final VerificationService verification;

    /** 가입 화면에 보여 줄 약관 한 건 */
    public record TermsView(long termsId, String type, int version, String title, String content, boolean required,
                            LocalDateTime effectiveAt) {
    }

    /** 인증번호 보내기 요청: 목적(JOIN·FIND_ID·RESET_PASSWORD·GUEST_PASSWORD·CHANGE_CONTACT)과 휴대전화 번호 */
    public record SendRequest(String purpose, String mobilePhone) {
    }

    /** 인증번호 확인 요청: 받은 인증번호 */
    public record ConfirmRequest(String code) {
    }

    /** GET /api/terms/join: 가입 화면의 지금 약관 목록(JOIN_TERMS 순서대로) */
    @GetMapping("/terms/join")
    public List<TermsView> joinTerms() {
        return signup.joinTerms().stream()
                .sorted((a, b) -> SignupService.JOIN_TERMS.indexOf(a.getTermsTypeCode()) - SignupService.JOIN_TERMS.indexOf(b.getTermsTypeCode()))
                .map(t -> new TermsView(t.getTermsId(), t.getTermsTypeCode(), t.getTermsVersion(), t.getTermsTitle(),
                        t.getTermsContent(), t.getRequired(), t.getEffectiveAt()))
                .toList();
    }

    /** GET /api/members/login-id-available: 이 아이디를 쓸 수 있는지 알려 준다 */
    @GetMapping("/members/login-id-available")
    public Map<String, Object> loginIdAvailable(@RequestParam String loginId) {
        return Map.of("loginId", loginId, "available", signup.loginIdAvailable(loginId));
    }

    /** 가입(JOIN)·아이디 찾기(FIND_ID)·비밀번호 재설정(RESET_PASSWORD)·비회원 주문 비밀번호 재설정(GUEST_PASSWORD)은 로그인 없이, 번호 변경(CHANGE_CONTACT)은 로그인해야 보낼 수 있다(인증목적코드 5개) */
    @PostMapping("/verifications")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> send(@RequestBody SendRequest r, HttpServletRequest req) {
        Long memberId = null;
        if (VerificationService.CHANGE_CONTACT.equals(r.purpose())) memberId = LoginSession.requireMemberId(req);
        else if (!java.util.Set.of(VerificationService.JOIN, VerificationService.FIND_ID, VerificationService.RESET_PASSWORD, VerificationService.GUEST_PASSWORD).contains(r.purpose()))
            throw com.shoppingmall.common.web.ApiException.badRequest("INVALID_PURPOSE", "인증 목적은 JOIN·FIND_ID·RESET_PASSWORD·GUEST_PASSWORD·CHANGE_CONTACT 중 하나입니다");
        MemberVerification v = verification.send(r.purpose(), r.mobilePhone(), memberId);
        return Map.of("verificationId", v.getMemberVerificationId(), "expiresAt", v.getExpiresAt());
    }

    /** POST /api/verifications/{id}/confirm: 인증번호가 맞는지 확인한다 */
    @PostMapping("/verifications/{id}/confirm")
    public Map<String, Object> confirm(@PathVariable long id, @RequestBody ConfirmRequest r) {
        verification.confirm(id, r.code());
        return Map.of("verificationId", id, "verified", true);
    }

    /** 아이디 찾기 요청: 이름, 휴대전화, 인증 요청 번호 */
    public record FindIdRequest(String name, String mobilePhone, Long verificationId) {
    }

    /** 비밀번호 재설정 요청: 아이디, 휴대전화, 인증 요청 번호, 새 비밀번호 */
    public record ResetPasswordRequest(String loginId, String mobilePhone, Long verificationId, String newPassword) {
    }

    /** 아이디 찾기(CUS-02): 이름 + 휴대전화 인증(FIND_ID). 아이디 가입이 아니면 loginId 비고 로그인 수단만 */
    @PostMapping("/members/find-id")
    public Map<String, Object> findId(@RequestBody FindIdRequest r) {
        return members.findId(r.name(), r.mobilePhone(), r.verificationId());
    }

    /** 비밀번호 재설정(CUS-02, D73): 아이디 + 휴대전화 인증(RESET_PASSWORD) 뒤 새 비밀번호 */
    @PostMapping("/members/reset-password")
    public Map<String, Object> resetPassword(@RequestBody ResetPasswordRequest r) {
        members.resetPassword(r.loginId(), r.mobilePhone(), r.verificationId(), r.newPassword());
        return Map.of("reset", true);
    }

    /** POST /api/members: 회원가입(201). 새 회원번호를 돌려준다 */
    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> signup(@RequestBody SignupService.SignupCommand c) {
        return Map.of("memberId", signup.signup(c));
    }
}
