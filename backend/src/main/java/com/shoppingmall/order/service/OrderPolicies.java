package com.shoppingmall.order.service;

import java.time.LocalDateTime;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.common.web.ApiException;

import lombok.RequiredArgsConstructor;

/**
 * 주문에 쓰는 정책 값. 정책 표는 고치지 않고 새 줄을 더하므로 "그 시각 이전의 가장 늦은 줄"을 쓴다.
 * - 주문정책(order_policy, 조건 83): 비회원 장바구니 보관 일수
 * - 배송비정책(delivery_fee_policy): 무료 기준 금액, 기본 배송비
 * - 추가배송비지역(extra_delivery_fee_area): 우편번호 범위, 적용 기간
 * - 결제정책(payment_policy): 결제수단별 결제기한분수
 */
@Service
@RequiredArgsConstructor
public class OrderPolicies {

    private final JdbcTemplate jdbc;

    /** 그 시각에 적용 중인 주문정책의 비회원 장바구니 보관 일수를 돌려준다. */
    public int guestCartKeepDays(LocalDateTime at) {
        return one("SELECT guest_cart_keep_day_count FROM order_policy WHERE policy_start_at <= ? "
                + "ORDER BY policy_start_at DESC LIMIT 1", at, "주문정책");
    }

    /**
     * 기본 배송비. 5-3 ★2(사용자 위임 → 실무 방식): 할인 뒤 상품 금액 합이 무료 기준 금액 이상이면 무료.
     * 쿠폰·적립금은 지금 0이라 빼지 않는다(생기면 다시 정함).
     */
    public int deliveryFee(int discountedProductTotal, LocalDateTime at) {
        var row = jdbc.queryForList("SELECT free_delivery_standard_amount, base_delivery_fee_amount FROM delivery_fee_policy "
                + "WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", at);
        if (row.isEmpty()) throw new IllegalStateException("배송비정책이 없습니다");
        int standard = ((Number) row.get(0).get("free_delivery_standard_amount")).intValue();
        int base = ((Number) row.get(0).get("base_delivery_fee_amount")).intValue();
        return discountedProductTotal >= standard ? 0 : base;
    }

    /** 그 시각의 기준 배송비(무료 기준과 상관없이). 되돌아온 물건 왕복 배송비 = 이 금액 × 2(조건 182, 2026-12-23 사용자 "ㅇ") */
    public int baseDeliveryFee(LocalDateTime at) {
        var row = jdbc.queryForList("SELECT base_delivery_fee_amount FROM delivery_fee_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", at);
        if (row.isEmpty()) throw new IllegalStateException("배송비정책이 없습니다");
        return ((Number) row.get(0).get("base_delivery_fee_amount")).intValue();
    }

    /** 추가 배송비: 그 시각에 적용 중인 지역 범위에 우편번호가 들면 그 금액. 무료 배송이어도 받는다(DLV-12) */
    public int extraDeliveryFee(String postalCode, LocalDateTime at) {
        var list = jdbc.queryForList("SELECT extra_delivery_fee_amount FROM extra_delivery_fee_area "
                + "WHERE start_postal_code <= ? AND end_postal_code >= ? AND area_start_at <= ? "
                + "AND (area_end_at IS NULL OR area_end_at > ?) ORDER BY extra_delivery_fee_area_id LIMIT 1",
                Integer.class, postalCode, postalCode, at, at);
        return list.isEmpty() ? 0 : list.get(0);
    }

    /** 결제기한 = 주문일시 + 고른 결제수단의 결제기한분수(D166) */
    public int paymentLimitMinutes(String paymentMethodCode, LocalDateTime at) {
        var list = jdbc.queryForList("SELECT payment_limit_minute_count FROM payment_policy WHERE payment_method_code = ? "
                + "AND policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", Integer.class, paymentMethodCode, at);
        if (list.isEmpty()) throw ApiException.badRequest("INVALID_PAYMENT_METHOD", "결제수단을 확인해 주세요");
        return list.get(0);
    }

    /** sql로 그 시각의 정책 값 하나(정수)를 읽어 돌려준다. 정책 줄이 없으면 오류를 던진다. */
    private int one(String sql, LocalDateTime at, String what) {
        var list = jdbc.queryForList(sql, Integer.class, at);
        if (list.isEmpty()) throw new IllegalStateException(what + "이 없습니다");
        return list.get(0);
    }
}
