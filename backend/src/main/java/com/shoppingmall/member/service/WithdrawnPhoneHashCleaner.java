package com.shoppingmall.member.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 탈퇴휴대전화해시는 탈퇴 시 저장하고 30일이 지나면 비운다(member.withdrawn_phone_hash 설명, D75). 매일 새벽 3시 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawnPhoneHashCleaner {

    private final JdbcTemplate jdbc;

    /** 탈퇴한 지 30일이 지난 회원의 탈퇴휴대전화해시를 비우고 비운 건수를 돌려준다 */
    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")
    public int clean() {
        int n = jdbc.update("UPDATE member SET withdrawn_phone_hash = NULL, updated_at = NOW() "
                + "WHERE withdrawn_phone_hash IS NOT NULL AND withdrawn_at < NOW() - INTERVAL ? DAY", Rules.WITHDRAWN_PHONE_HASH_DAYS);
        if (n > 0) log.info("탈퇴휴대전화해시 {}건 비움(30일 지남)", n);
        return n;
    }
}
