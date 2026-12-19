package com.shoppingmall.member.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.MemberVerification;
import com.shoppingmall.member.repository.MemberVerificationRepository;

import lombok.RequiredArgsConstructor;

/** 휴대전화 인증(가짜 문자). 6자리 번호를 보내고, 맞히면 그 인증 요청을 가입·번호 변경에 한 번 쓸 수 있다 */
@Service
@RequiredArgsConstructor
public class VerificationService {

    public static final String JOIN = "JOIN", CHANGE_CONTACT = "CHANGE_CONTACT", FIND_ID = "FIND_ID", RESET_PASSWORD = "RESET_PASSWORD";

    private final MemberVerificationRepository verifications;
    private final CryptoService crypto;
    private final SmsSender sms;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public MemberVerification send(String purpose, String phone, Long memberId) {
        Rules.mobile(phone);
        String code = String.format("%06d", random.nextInt(1_000_000));
        LocalDateTime now = LocalDateTime.now().withNano(0);
        MemberVerification v = verifications.save(new MemberVerification(memberId, purpose, "SMS", phone,
                crypto.hmac("code:" + code), now.plusMinutes(Rules.CODE_EXPIRE_MINUTES)));
        sms.send(phone, "[쇼핑몰] 인증번호 " + code + " (" + Rules.CODE_EXPIRE_MINUTES + "분 안에 입력)");
        return v;
    }

    /** 틀리면 시도횟수를 올린다(오류를 돌려줘도 횟수는 저장되게 noRollbackFor). 5번 틀리면 그 요청은 더 못 씀 */
    @Transactional(noRollbackFor = ApiException.class)
    public void confirm(long verificationId, String code) {
        MemberVerification v = verifications.findById(verificationId)
                .orElseThrow(() -> ApiException.notFound("VERIFICATION_NOT_FOUND", "인증 요청이 없습니다"));
        LocalDateTime now = LocalDateTime.now();
        if (v.getVerifiedAt() != null) throw ApiException.conflict("ALREADY_VERIFIED", "이미 인증했습니다");
        if (!v.getExpiresAt().isAfter(now)) throw ApiException.badRequest("CODE_EXPIRED", "인증 시간이 지났습니다. 다시 받아 주세요");
        if (v.getAttemptCount() >= Rules.CODE_MAX_ATTEMPTS)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "5번 틀렸습니다. 인증번호를 다시 받아 주세요");
        if (code == null || !crypto.hmac("code:" + code.trim()).equals(v.getVerificationHash())) {
            v.wrong();
            throw ApiException.badRequest("WRONG_CODE", "인증번호가 맞지 않습니다(" + v.getAttemptCount() + "/5)");
        }
        v.verified(now.withNano(0));
    }

    /** 인증을 마친 요청인지, 목적·번호가 같은지, 30분 안인지, 아직 안 썼는지 확인한다 */
    public MemberVerification requireVerified(long verificationId, String purpose, String phone, Long memberId) {
        MemberVerification v = verifications.findById(verificationId)
                .orElseThrow(() -> ApiException.badRequest("NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요"));
        boolean ok = v.getVerifiedAt() != null
                && v.getVerificationPurposeCode().equals(purpose)
                && v.getVerificationTarget().equals(phone)
                && v.getVerifiedAt().plusMinutes(Rules.VERIFIED_VALID_MINUTES).isAfter(LocalDateTime.now())
                && (memberId == null ? v.getMemberId() == null : memberId.equals(v.getMemberId()));
        if (!ok) throw ApiException.badRequest("NOT_VERIFIED", "휴대전화 인증을 다시 해 주세요");
        return v;
    }
}
