package com.shoppingmall.member.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 보관 기간이 지난 로그인이력·인증요청을 지운다(D266). 매일 한 번.
 * 로그인이력은 로그인일시부터, 인증요청은 만료일시부터 3개월. 탈퇴 회원도 같은 기준이다.
 * (탈퇴할 때 인증요청을 바로 지우는 것은 MemberService, D75)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpiredRecordCleaner {

    private final JdbcTemplate jdbc;

    @Scheduled(cron = "0 10 3 * * *", zone = "Asia/Seoul")
    public int deleteLoginHistory() {
        int n = jdbc.update("DELETE FROM login_history WHERE login_at < NOW() - INTERVAL ? MONTH", Rules.LOGIN_HISTORY_MONTHS);
        if (n > 0) log.info("로그인이력 {}건 지움({}개월 지남)", n, Rules.LOGIN_HISTORY_MONTHS);
        return n;
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Seoul")
    public int deleteVerifications() {
        int n = jdbc.update("DELETE FROM member_verification WHERE expires_at < NOW() - INTERVAL ? MONTH", Rules.VERIFICATION_MONTHS);
        if (n > 0) log.info("인증요청 {}건 지움(만료 뒤 {}개월 지남)", n, Rules.VERIFICATION_MONTHS);
        return n;
    }
}
