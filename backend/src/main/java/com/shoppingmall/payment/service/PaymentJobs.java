package com.shoppingmall.payment.service;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 결제 영역의 자동 작업 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentJobs {

    private final JdbcTemplate jdbc;
    private final PaymentService payments;
    private final com.shoppingmall.common.JobSteps steps;

    /**
     * 응답이 끊겨 승인중으로 남은 결제와 요청 상태로 남은 결제취소를 대행사에 다시 조회(조건 97·233). 1분마다, 1분 넘게 지난 것만.
     * 주문 줄을 먼저 잠근다(조건 96).
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    public int resolveUnanswered() {
        List<Long> pays = jdbc.queryForList("SELECT payment_id FROM payment WHERE payment_status_code = 'IN_PROGRESS' "
                + "AND updated_at <= NOW() - INTERVAL 1 MINUTE ORDER BY payment_id LIMIT 50", Long.class);
        steps.each("승인중 결제 재조회", pays, id -> {   // 한 건씩 따로(JobSteps). lookupAndApply는 상태를 다시 봄
            jdbc.queryForList("SELECT o.order_id FROM orders o JOIN payment_collection pc ON pc.order_id = o.order_id "
                    + "JOIN payment p ON p.payment_collection_id = pc.payment_collection_id WHERE p.payment_id = ? FOR UPDATE", id);
            payments.lookupAndApply(id, null);
            return true;
        });
        List<Long> cancels = jdbc.queryForList("SELECT payment_cancel_id FROM payment_cancel WHERE cancel_status_code = 'REQUESTED' "
                + "AND cancel_actor_code <> 'PROVIDER' AND updated_at <= NOW() - INTERVAL 1 MINUTE ORDER BY payment_cancel_id LIMIT 50", Long.class);
        steps.each("요청 상태 결제취소 재조회", cancels, id -> { payments.resolveCancel(id); return true; });
        return pays.size() + cancels.size();
    }

    /** 1분마다: 납부기한이 지난 추가배송비 수납을 기한만료로(결제 조건 273. 결제창을 닫았으면 주소는 그대로) */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public int expireExtraCollections() {
        return payments.expireExtraCollections();
    }

    /**
     * 가상계좌 환불 처리중(PENDING)인 결제를 1시간마다 재조회(결제 조건 271, D287. 1시간은 설계에 '출처 없음(Claude 생각)'으로 적힘).
     * 주문 줄을 먼저 잠근다(조건 96). 다 맞춘 뒤 환불기한이 지났는데 아직 처리중인 환불은 관리자 확인 대상으로 로그에 남긴다.
     */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    public int syncVirtualAccountRefunds() {
        List<Long> pays = jdbc.queryForList("SELECT DISTINCT payment_id FROM payment_cancel "
                + "WHERE virtual_account_refund_status_code = 'PENDING' ORDER BY payment_id LIMIT 50", Long.class);
        steps.each("가상계좌 환불 재조회", pays, id -> {   // 한 건씩 따로(JobSteps)
            jdbc.queryForList("SELECT o.order_id FROM orders o JOIN payment_collection pc ON pc.order_id = o.order_id "
                    + "JOIN payment p ON p.payment_collection_id = pc.payment_collection_id WHERE p.payment_id = ? FOR UPDATE", id);
            payments.syncVirtualAccountRefund(id);
            return true;
        });
        List<Long> overdue = jdbc.queryForList("SELECT DISTINCT r.refund_id FROM refund r JOIN payment_cancel c ON c.refund_id = r.refund_id "
                + "WHERE r.refund_status_code = 'IN_PROGRESS' AND c.virtual_account_refund_status_code = 'PENDING' "
                + "AND r.refund_due_at < NOW() ORDER BY r.refund_id", Long.class);
        if (!overdue.isEmpty()) log.warn("환불기한이 지났는데 가상계좌 환불이 아직 처리중(관리자 확인 필요): 환불 {}", overdue);
        return pays.size();
    }

    /**
     * 개인정보를 기한 뒤 비움. 매일 새벽 3시 30분.
     * - 대행사 요청·통지 원문: 파기예정일시가 지나면(조건 124)
     * - 결제 IP: 결제요청일시 + 90일(조건 238)
     * - 환불 계좌: 환불을 마친 날 + 90일(조건 151)
     */
    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    @Transactional
    public void destroyExpiredPersonalData() {
        int a = jdbc.update("UPDATE payment_provider_request SET provider_request_raw_text = NULL, provider_response_raw_text = NULL, "
                + "updated_at = NOW() WHERE raw_text_destroy_due_at <= NOW() "
                + "AND (provider_request_raw_text IS NOT NULL OR provider_response_raw_text IS NOT NULL)");
        int b = jdbc.update("UPDATE payment_provider_notification SET notification_raw_text = NULL, updated_at = NOW() "
                + "WHERE raw_text_destroy_due_at <= NOW() AND notification_raw_text IS NOT NULL");
        int c = jdbc.update("UPDATE payment SET payment_ip_address = NULL, updated_at = NOW() "
                + "WHERE payment_requested_at <= NOW() - INTERVAL 90 DAY AND payment_ip_address IS NOT NULL");
        int d = jdbc.update("UPDATE refund SET refund_bank_code = NULL, refund_account_number = NULL, refund_account_holder_name = NULL, "
                + "updated_at = NOW() WHERE refund_status_code = 'DONE' AND refund_completed_at <= NOW() - INTERVAL 90 DAY "
                + "AND refund_account_number IS NOT NULL");
        if (a + b + c + d > 0) log.info("결제 개인정보 비움: 요청원문 {}, 통지원문 {}, IP {}, 환불계좌 {}", a, b, c, d);
    }
}
