package com.shoppingmall.member.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.ops.ShopMetrics;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.*;
import com.shoppingmall.member.repository.*;

import lombok.RequiredArgsConstructor;

/** 아이디 로그인. 성공·실패를 모두 로그인 이력에 남기고, 5번 틀리면 30분 잠근다 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final MemberLoginRepository logins;
    private final MemberPasswordRepository passwords;
    private final MemberRepository members;
    private final LoginHistoryRepository histories;
    private final PasswordEncoder encoder;
    private final ShopMetrics metrics;   // 로그인 실패 급증 경보(관측·경보 1단계)
    private String dummyHash;

    /** 아이디가 없는지 비밀번호가 틀렸는지 알려 주지 않는다 */
    private static ApiException wrong() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "아이디 또는 비밀번호가 맞지 않습니다");
    }

    /** 실패해도 이력·실패횟수는 저장되어야 하므로 ApiException이 나도 커밋한다 */
    @Transactional(noRollbackFor = ApiException.class)
    public long login(String loginId, String password, String ip, String userAgent) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        MemberLogin login = loginId == null ? null
                : logins.findByLoginMethodCodeAndLoginIdentifier(MemberLogin.ID, loginId).orElse(null);
        // 잠그고 읽음: 같은 회원의 로그인이 겹치면 서로 기다리다 멈추거나(500), 틀린 횟수를 하나만 셀 수 있던 것 고침(2026-12-21)
        MemberPassword pw = login == null ? null : passwords.findWithLockByMemberId(login.getMemberId()).orElse(null);
        Long memberId = login == null ? null : login.getMemberId();
        if (pw == null) {
            if (dummyHash == null) dummyHash = encoder.encode("dummy-password");
            encoder.matches(password == null ? "" : password, dummyHash);   // 응답 시간으로 아이디 유무를 못 알게
            fail(memberId, now, ip, userAgent, "NO_ACCOUNT");
            throw wrong();
        }
        if (pw.isLocked(now)) {
            fail(memberId, now, ip, userAgent, "LOCKED");
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "비밀번호를 5번 틀려 "
                    + pw.getLockedUntilAt().format(DateTimeFormatter.ofPattern("HH:mm")) + "까지 로그인할 수 없습니다");
        }
        if (password == null || !encoder.matches(password, pw.getPasswordHash())) {
            pw.failed(now, Rules.LOGIN_MAX_FAILURES, Rules.LOGIN_LOCK_MINUTES);
            fail(memberId, now, ip, userAgent, "WRONG_PASSWORD");
            if (pw.isLocked(now)) throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "비밀번호를 5번 틀려 " + Rules.LOGIN_LOCK_MINUTES + "분 동안 로그인할 수 없습니다");
            throw wrong();
        }
        Member m = members.findWithLockByMemberId(memberId).orElseThrow();
        if (!m.isActive()) {   // 정지 회원(탈퇴 회원은 로그인 수단이 지워져 여기까지 오지 않음)
            fail(memberId, now, ip, userAgent, "SUSPENDED");
            throw new ApiException(HttpStatus.FORBIDDEN, "MEMBER_SUSPENDED", "이용이 정지된 계정입니다. 고객센터에 문의해 주세요");
        }
        pw.succeeded();
        m.loggedIn(now);
        histories.save(new LoginHistory(memberId, MemberLogin.ID, now, true, ip, userAgent));
        metrics.login("SUCCESS");
        return memberId;
    }

    /** 로그인 실패를 로그인 이력에 남기고, 실패 사유를 운영 지표에 센다 */
    private void fail(Long memberId, LocalDateTime now, String ip, String userAgent, String reason) {
        histories.save(new LoginHistory(memberId, MemberLogin.ID, now, false, ip, userAgent));
        metrics.login(reason);
    }
}
