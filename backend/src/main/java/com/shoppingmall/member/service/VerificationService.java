package com.shoppingmall.member.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.MemberVerification;
import com.shoppingmall.member.repository.MemberVerificationRepository;

import lombok.RequiredArgsConstructor;

/** 휴대전화 인증(가짜 문자). 6자리 번호를 보내고, 맞히면 그 인증 요청을 가입·번호 변경에 한 번 쓸 수 있다(비회원 주문 비밀번호 재설정도) */
@Service
@RequiredArgsConstructor
public class VerificationService {

    public static final String JOIN = "JOIN", CHANGE_CONTACT = "CHANGE_CONTACT", FIND_ID = "FIND_ID", RESET_PASSWORD = "RESET_PASSWORD",
            GUEST_PASSWORD = "GUEST_PASSWORD";   // 비회원 주문 비밀번호 재설정(2026-12-28 사용자 "반영해", ★)

    private final MemberVerificationRepository verifications;
    private final CryptoService crypto;
    private final SmsSender sms;
    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();

    /** 개발용 고정 인증번호(사용자 지시 2026-12-28: 가짜 문자라 번호를 볼 수 없어 가입이 막힘 → 관리자 1234와 같은 방식).
     *  설정 member.sms-dev-code ← backend/.env의 MEMBER_SMS_DEV_CODE(숫자 6자리). 비우면 꺼지고 평소처럼 무작위 번호.
     *  켜져 있어도 보내기 횟수·5번 틀림·10분 만료 규칙은 그대로 */
    @org.springframework.beans.factory.annotation.Value("${member.sms-dev-code:}")
    private String devCode;

    @org.springframework.beans.factory.annotation.Value("${admin.allowed-ips:}")
    private String allowedIps;

    /** 개발용 인증번호가 켜져 있으면 true */
    private boolean devCodeOn() { return devCode != null && !devCode.isBlank(); }

    /** 6자리 숫자가 아니면 서버를 켜지 않고, 허용 IP를 채운 서버(운영)에서 켜져 있어도 켜지 않음(관리자 개발용 번호와 같은 안전장치 ◆) */
    @jakarta.annotation.PostConstruct
    void checkDevCode() {
        if (!devCodeOn()) return;
        if (!devCode.matches("\\d{6}"))
            throw new IllegalStateException("MEMBER_SMS_DEV_CODE는 숫자 6자리여야 합니다");
        if (allowedIps != null && !allowedIps.isBlank())
            throw new IllegalStateException("ADMIN_ALLOWED_IPS가 있는 서버(운영)에서는 MEMBER_SMS_DEV_CODE를 비워야 합니다");
        org.slf4j.LoggerFactory.getLogger(VerificationService.class)
                .warn("휴대전화 인증 개발용 번호가 켜져 있음(MEMBER_SMS_DEV_CODE). 운영에서는 비울 것");
    }

    /** 인증번호 보내기: 같은 번호·같은 목적은 10분에 5번까지만 허용하고, 새 인증 요청을 만들어 문자를 보낸다 */
    @Transactional
    public MemberVerification send(String purpose, String phone, Long memberId) {
        Rules.mobile(phone);
        // 같은 번호·같은 목적은 10분에 5번까지. 번호는 암호화돼 있어(매번 다른 암호문) 그 목적의 최근 요청만 풀어서 셈.
        // 동시에 두 번 눌러 둘 다 4번째로 세지 않게 번호마다 DB 이름 잠금으로 줄을 세움(트랜잭션 끝까지 같은 연결)
        String h = crypto.phoneHash(phone), lock = "verify:" + h.substring(0, Math.min(48, h.length()));   // 잠금 이름은 64자까지
        Integer got = jdbc.queryForObject("SELECT GET_LOCK(?, 5)", Integer.class, lock);
        if (got == null || got != 1) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TRY_AGAIN", "잠시 뒤에 다시 시도해 주세요");
        // 커밋한 뒤에 풀어야 다음 요청이 이 줄을 셈(READ COMMITTED). 끝난 뒤에도 같은 연결이라 여기서 풂
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /** 트랜잭션이 끝난 뒤 번호별 DB 잠금을 푼다 */
            @Override
            public void afterCompletion(int status) {
                jdbc.queryForObject("SELECT RELEASE_LOCK(?)", Integer.class, lock);
            }
        });
        LocalDateTime from = LocalDateTime.now().minusMinutes(Rules.CODE_SEND_WINDOW_MINUTES);
        long sent = jdbc.queryForList("SELECT verification_target FROM member_verification WHERE verification_purpose_code = ? AND created_at > ?",
                String.class, purpose, from).stream().filter(t -> phone.equals(crypto.decrypt(t))).count();
        if (sent >= Rules.CODE_SEND_LIMIT)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_SENDS",
                    "인증번호를 너무 여러 번 받았습니다. " + Rules.CODE_SEND_WINDOW_MINUTES + "분 뒤에 다시 시도해 주세요");
        return issue(purpose, phone, memberId);
    }

    /** 6자리 인증번호를 만들어 해시만 저장(만료 일시 포함)하고 문자로 보낸다. 만든 인증 요청을 돌려준다 */
    private MemberVerification issue(String purpose, String phone, Long memberId) {
        String code = devCodeOn() ? devCode : String.format("%06d", random.nextInt(1_000_000));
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
