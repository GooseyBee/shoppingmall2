package com.shoppingmall.common;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 시험이 돌리는 날에 상관없이 같은 정책을 쓰게 함.
 * 기초 자료에는 2027-01-01, 2027-07-01에 시작하는 정책 줄이 있어서(배송비 3,300원·3,500원, 자동 구매확정 8일·10일 등),
 * 금액을 숫자로 확인하는 시험은 그날부터 값이 달라짐. 그 줄들의 시작일을 먼 뒤로 밀어 2026-07-01 정책이 계속 쓰이게 함.
 * 시험이 @Transactional이라 끝나면 되돌아감. 정책이 날짜에 따라 바뀌는 것 자체는 정책 시험(policy/)이 따로 확인함.
 */
public final class TestPolicies {

    private TestPolicies() { }

    private static final String[] TABLES = { "order_policy", "payment_policy", "delivery_fee_policy", "return_policy" };

    /** 2027-01-01부터 시작하는 정책 줄을 100년 뒤로 밀어, 2026년 하반기 정책으로 고정함 */
    public static void pinTo2026(JdbcTemplate jdbc) {
        for (String t : TABLES)
            jdbc.update("UPDATE " + t + " SET policy_start_at = policy_start_at + INTERVAL 100 YEAR WHERE policy_start_at >= '2027-01-01'");
    }
}
