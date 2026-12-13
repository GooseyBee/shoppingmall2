package com.shoppingmall.order.service;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 주문 영역의 자동 작업 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderJobs {

    private final JdbcTemplate jdbc;
    private final OrderService orders;

    /**
     * 결제기한이 지난 입금 전 주문을 자동 취소(조건 38): 시스템이 바꾸고 사유는 PAYMENT_EXPIRED, 잡아 둔 개수를 되돌림(조건 58).
     * 1분마다. 결제수납·입금대기 결제도 기한만료로 바꾼다(결제 조건 100·215). 가상계좌는 발급 때 결제기한이 입금기한으로 바뀐다(조건 106).
     * 승인중 결제가 있는 주문은 재조회로 결과가 정해질 때까지 건너뛴다(조건 96·233).
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 15_000)
    @Transactional
    public int cancelExpiredOrders() {
        List<Long> ids = jdbc.queryForList("SELECT o.order_id FROM orders o WHERE o.payment_expires_at <= NOW() "
                + "AND EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.order_id AND oi.order_item_status_code = 'PENDING') "
                + "AND NOT EXISTS (SELECT 1 FROM payment_collection pc JOIN payment p ON p.payment_collection_id = pc.payment_collection_id "
                + "  WHERE pc.order_id = o.order_id AND p.payment_status_code = 'IN_PROGRESS') "
                + "FOR UPDATE", Long.class);
        int n = 0;
        for (long id : ids) if (orders.cancelPending(id, "SYSTEM", "PAYMENT_EXPIRED", null, false)) n++;
        if (n > 0) log.info("결제기한 지난 주문 {}건 자동 취소", n);
        return n;
    }

    /** 만료된 비회원 장바구니를 담은 상품과 함께 지움(조건 11). 매일 새벽 4시 */
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    @Transactional
    public int deleteExpiredGuestCarts() {
        jdbc.update("DELETE ci FROM cart_item ci JOIN cart c ON c.cart_id = ci.cart_id WHERE c.member_id IS NULL AND c.expires_at <= NOW()");
        int n = jdbc.update("DELETE FROM cart WHERE member_id IS NULL AND expires_at <= NOW()");
        if (n > 0) log.info("만료된 비회원 장바구니 {}개 지움", n);
        return n;
    }
}
