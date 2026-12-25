package com.shoppingmall.privacy;

import java.util.List;
import java.util.function.LongPredicate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.shoppingmall.member.service.MemberService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 개인정보 분리보관·파기의 자동 작업. 하나가 실패해도 나머지는 계속한다(회원·주문마다 트랜잭션이 따로) */
@Slf4j
@Component
@RequiredArgsConstructor
public class PrivacyJobs {

    private final JdbcTemplate jdbc;
    private final MemberService members;
    private final OrderPrivacyService privacy;

    /** 탈퇴하거나 동의를 철회할 때 끝나지 않았던 주문이 끝났으면 분리보관(D102·D231). 1분마다 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public int archiveFinished() {
        int m = each("탈퇴 회원", jdbc.queryForList("SELECT member_id FROM member WHERE member_status_code = 'WITHDRAWN' "
                + "AND personal_data_removed_at IS NULL", Long.class), members::finishWithdrawal);
        int g = each("동의 철회 주문", jdbc.queryForList("SELECT DISTINCT o.order_id FROM orders o JOIN order_terms_agreement a "
                + "ON a.order_id = o.order_id JOIN terms t ON t.terms_id = a.terms_id WHERE t.terms_type_code = 'GUEST_PRIVACY' "
                + "AND a.revoked_at IS NOT NULL AND o.member_id IS NULL AND o.personal_data_removed_at IS NULL", Long.class),
                id -> privacy.archive(id, OrderPrivacyService.CONSENT_REVOKED));
        // 옮긴 뒤 불량 반품을 받은 주문이 다시 끝남(조건 280). 끝났으면 회수지가 비므로 다시 고르지 않음
        int r = each("옮긴 뒤 반품한 주문", jdbc.queryForList("SELECT DISTINCT o.order_id FROM orders o JOIN return_request rr ON rr.order_id = o.order_id "
                + "WHERE o.personal_data_removed_at IS NOT NULL AND rr.pickup_base_address IS NOT NULL", Long.class), privacy::closeAgain);
        if (m + g + r > 0) log.info("분리보관: 탈퇴 회원 {}명, 동의 철회 주문 {}건, 옮긴 뒤 반품 {}건", m, g, r);
        return m + g + r;
    }

    /** 미결제 취소 주문 30일, 끝난 주문 5년 뒤 비움(조건 53·54). 보관 기한이 지난 줄 삭제. 매일 새벽 4시 10분 */
    @Scheduled(cron = "0 10 4 * * *", zone = "Asia/Seoul")
    public int eraseOverdue() {
        // 모두 취소됐거나(미결제 후보) 주문한 지 5년이 지난 것만 살펴봄
        int n = each("기한 지난 주문", jdbc.queryForList("SELECT o.order_id FROM orders o WHERE o.personal_data_removed_at IS NULL "
                + "AND (o.ordered_at < NOW() - INTERVAL 5 YEAR OR NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.order_id "
                + "AND oi.order_item_status_code <> 'CANCELED'))", Long.class), privacy::eraseIfDue);
        int a = privacy.deleteExpiredArchives();
        if (n + a > 0) log.info("개인정보 파기: 기한 지난 주문 {}건, 보관 줄 {}개", n, a);
        return n + a;
    }

    private final java.util.concurrent.atomic.LongAdder failures = new java.util.concurrent.atomic.LongAdder();

    /** 서버가 켜진 뒤 개인정보 자동 작업이 실패한 횟수를 돌려준다(점검용). */
    public long failuresSinceStartup() { return failures.sum(); }

    /** ids마다 work를 따로 실행하고, 하나가 예외로 실패해도 기록만 남기고 다음으로 넘어간다. 처리에 성공한 수를 돌려준다. */
    private int each(String what, List<Long> ids, LongPredicate work) {
        int n = 0;
        for (long id : ids) {
            try {
                if (work.test(id)) n++;
            } catch (RuntimeException e) {
                failures.increment();
                log.error("개인정보 처리 실패: {} {}", what, id, e);
            }
        }
        return n;
    }
}
