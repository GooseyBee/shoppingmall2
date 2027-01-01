package com.shoppingmall.order;

import com.shoppingmall.order.service.OrderPolicies;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 정책이 시작 시각에 맞춰 바뀌는지를 기초 자료 그대로(TestPolicies로 밀지 않고) 확인함.
 * 흐름 시험(주문·결제·배송)은 2026년 정책으로 고정해 돌리므로, "그 시각의 정책을 고르는가"는 여기서 따로 봄(교차 검토 02, 검토자 제안).
 * 시각을 인자로 넘기므로 시험을 돌리는 날과 상관없음.
 */
@SpringBootTest
@Transactional
class PolicyBoundaryTest {

    @Autowired OrderPolicies policies;

    static final LocalDateTime Y2027 = LocalDateTime.of(2027, 1, 1, 0, 0), JULY = LocalDateTime.of(2027, 7, 1, 0, 0);

    @Test
    void 기본_배송비는_시작_시각_직전과_정각에_갈림() {
        assertThat(policies.deliveryFee(40000, Y2027.minusSeconds(1))).isEqualTo(3000);
        assertThat(policies.deliveryFee(40000, Y2027)).isEqualTo(3300);
        assertThat(policies.deliveryFee(40000, JULY.minusSeconds(1))).isEqualTo(3300);
        assertThat(policies.deliveryFee(40000, JULY)).isEqualTo(3500);
        assertThat(policies.baseDeliveryFee(JULY)).isEqualTo(3500);
        assertThat(policies.deliveryFee(50000, JULY)).isZero();          // 무료 기준 5만 원은 그대로
    }

    @Test
    void 카드_결제기한과_비회원_장바구니_보관일도_시작_시각에_갈림() {
        assertThat(policies.paymentLimitMinutes("CARD", Y2027.minusSeconds(1))).isEqualTo(30);
        assertThat(policies.paymentLimitMinutes("CARD", Y2027)).isEqualTo(20);
        assertThat(policies.guestCartKeepDays(JULY.minusSeconds(1))).isEqualTo(30);
        assertThat(policies.guestCartKeepDays(JULY)).isEqualTo(45);
    }
}
