package com.shoppingmall;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 점검 5단계(2026-12-23): DB에 쌓인 자료가 서로 맞는지(합계 칸 = 기록의 합 등). 각 질의는 '어긋난 줄 수'를 세며 모두 0이어야 함.
 * 지금 DB(개발 예시 + 흐름 점검으로 만든 자료)를 그대로 읽기만 함.
 */
@SpringBootTest
class DataIntegrityTest {

    @Autowired JdbcTemplate jdbc;

    static final Map<String, String> CHECKS = new LinkedHashMap<>();
    static {
        CHECKS.put("회원 적립금 잔액 = 적립금 기록의 합",
                "SELECT COUNT(*) FROM member m WHERE m.point_balance_amount <> COALESCE((SELECT SUM(point_change_amount) FROM point_history h WHERE h.member_id = m.member_id), 0)");
        CHECKS.put("적립금 잔액이 음수가 아님", "SELECT COUNT(*) FROM member WHERE point_balance_amount < 0");
        CHECKS.put("기록마다 '바뀐 뒤 잔액' = 그때까지의 합",
                "SELECT COUNT(*) FROM point_history h WHERE h.point_balance_after_amount <> (SELECT SUM(x.point_change_amount) FROM point_history x "
                        + "WHERE x.member_id = h.member_id AND x.point_history_id <= h.point_history_id)");
        CHECKS.put("한 주문상품에 적립(EARN)은 한 번",
                "SELECT COUNT(*) FROM (SELECT order_item_id FROM point_history WHERE point_change_type_code = 'EARN' GROUP BY order_item_id HAVING COUNT(*) > 1) x");
        CHECKS.put("적립 취소가 그 줄의 적립보다 크지 않음",
                "SELECT COUNT(*) FROM (SELECT order_item_id FROM point_history WHERE point_change_type_code IN ('EARN','EARN_CNCL') AND order_item_id IS NOT NULL "
                        + "GROUP BY order_item_id HAVING SUM(point_change_amount) < 0) x");
        CHECKS.put("주문 결제예정 = 정가 − 상품할인 − 쿠폰 + 배송비 + 추가배송비 − 적립금",
                "SELECT COUNT(*) FROM orders WHERE expected_payment_amount <> normal_total_amount - product_discount_total_amount - coupon_discount_total_amount "
                        + "+ delivery_fee_amount + extra_delivery_fee_amount - used_point_amount");
        CHECKS.put("주문 정가 = 주문상품 줄(나뉜 줄 포함) 정가×수량 합",
                "SELECT COUNT(*) FROM orders o WHERE o.normal_total_amount <> (SELECT SUM(normal_unit_price * order_quantity) FROM order_item i WHERE i.order_id = o.order_id)");
        CHECKS.put("주문 쿠폰할인·적립금 = 줄의 합",
                "SELECT COUNT(*) FROM orders o WHERE o.coupon_discount_total_amount <> (SELECT COALESCE(SUM(coupon_discount_amount), 0) FROM order_item i WHERE i.order_id = o.order_id) "
                        + "OR o.used_point_amount <> (SELECT COALESCE(SUM(point_discount_amount), 0) FROM order_item i WHERE i.order_id = o.order_id)");
        CHECKS.put("줄 결제액 = 정가×수량 − 할인들",
                "SELECT COUNT(*) FROM order_item WHERE order_item_payment_amount <> normal_unit_price * order_quantity - product_discount_amount - coupon_discount_amount - point_discount_amount");
        CHECKS.put("주문 결제예정 = 줄 결제액 합 + 배송비들",
                "SELECT COUNT(*) FROM orders o WHERE o.expected_payment_amount <> (SELECT SUM(order_item_payment_amount) FROM order_item i WHERE i.order_id = o.order_id) "
                        + "+ o.delivery_fee_amount + o.extra_delivery_fee_amount");
        CHECKS.put("승인액이 요청액보다 크지 않음", "SELECT COUNT(*) FROM payment WHERE approved_payment_amount > requested_payment_amount");
        CHECKS.put("결제 취소 합계 = 완료된 취소 줄의 합",
                "SELECT COUNT(*) FROM payment p WHERE p.canceled_total_amount <> (SELECT COALESCE(SUM(cancel_amount), 0) FROM payment_cancel c WHERE c.payment_id = p.payment_id AND c.cancel_status_code = 'DONE')");
        CHECKS.put("취소 합계가 승인액보다 크지 않음", "SELECT COUNT(*) FROM payment WHERE canceled_total_amount > COALESCE(approved_payment_amount, 0)");
        CHECKS.put("결제됨(PAID·일부취소)이면 승인액이 있음",
                "SELECT COUNT(*) FROM payment WHERE payment_status_code IN ('PAID','PARTIAL_CANCELED') AND approved_payment_amount IS NULL");
        CHECKS.put("환불액 ≤ 그 주문의 승인 결제 합 + 쓴 적립금",
                "SELECT COUNT(*) FROM refund r JOIN orders o USING (order_id) WHERE r.refund_amount > o.used_point_amount + (SELECT COALESCE(SUM(p.approved_payment_amount), 0) "
                        + "FROM payment p JOIN payment_collection pc USING (payment_collection_id) WHERE pc.order_id = r.order_id)");
        CHECKS.put("완료된 수금(0원 초과)에는 승인된 결제가 있음",
                "SELECT COUNT(*) FROM payment_collection pc WHERE pc.collection_status_code = 'DONE' AND pc.collection_amount > 0 "
                        + "AND NOT EXISTS (SELECT 1 FROM payment p WHERE p.payment_collection_id = pc.payment_collection_id AND p.approved_payment_amount IS NOT NULL)");
        CHECKS.put("재고 수가 음수가 아님", "SELECT COUNT(*) FROM product_variant WHERE stock_quantity < 0 OR reserved_quantity < 0 OR held_quantity < 0");
        CHECKS.put("잡아 둔 + 묶인 개수 ≤ 창고 개수", "SELECT COUNT(*) FROM product_variant WHERE reserved_quantity + held_quantity > stock_quantity");
        CHECKS.put("창고·묶인 개수 = 재고변동이력의 합(관리자 '이력 합계와 다름' 점검과 같음)",
                "SELECT COUNT(*) FROM product_variant v LEFT JOIN (SELECT product_variant_id, SUM(stock_change_quantity) s, SUM(held_change_quantity) h "
                        + "FROM stock_change_history GROUP BY product_variant_id) x USING (product_variant_id) "
                        + "WHERE v.stock_quantity <> COALESCE(x.s, 0) OR v.held_quantity <> COALESCE(x.h, 0)");
        CHECKS.put("배송중 상품에는 취소되지 않은 송장이 있음",
                "SELECT COUNT(*) FROM order_item i WHERE i.order_item_status_code = 'SHIPPING' AND NOT EXISTS (SELECT 1 FROM delivery_item di "
                        + "JOIN delivery d USING (delivery_id) WHERE di.order_item_id = i.order_item_id AND d.delivery_status_code <> 'CANCELED')");
    }

    /** 위 CHECKS의 질의를 모두 돌려, 어긋난 줄이 하나도 없는지(모두 0줄) 검사한다. */
    @Test
    void 합계와_기록이_서로_맞는다() {
        List<String> bad = new ArrayList<>();
        CHECKS.forEach((name, sql) -> {
            Integer n = jdbc.queryForObject(sql, Integer.class);
            if (n == null || n != 0) bad.add(name + ": " + n + "줄 어긋남");
        });
        System.out.println("무결성 점검 " + CHECKS.size() + "개, 어긋난 것 " + bad);
        assertThat(bad).isEmpty();
    }
}
