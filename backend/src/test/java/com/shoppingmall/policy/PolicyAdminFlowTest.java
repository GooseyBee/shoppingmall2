package com.shoppingmall.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.order.service.OrderPolicies;

/** 기준(정책) 관리 시험(5-19): 새 줄만, 시작은 지금보다 뒤, 시작 전만 지움, 지역 겹침 금지(조건 199). 끝나면 되돌림 */
@SpringBootTest
@Transactional
class PolicyAdminFlowTest {

    @Autowired PolicyAdminService policies;
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderPolicies orderPolicies;

    static final long BY = 3L;
    final LocalDateTime now = LocalDateTime.now().withNano(0);

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 아니면 "OK"를 돌려준다. */
    String code(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e.getCode();
        }
        return "OK";
    }

    /**
     * 배송비·결제·주문 기준은 지금보다 뒤에 시작하는 새 줄로만 더할 수 있고, 시작 전인 줄만 지울 수 있는지 검사한다.
     * 같은 시작 일시, 잘못된 결제 수단·입금 기한·일수도 막는지 본다.
     */
    @Test
    void 기준은_지금보다_뒤에_시작하는_새_줄로만_더하고_시작전만_지움() {
        assertThat(code(() -> policies.addDeliveryFee(now.minusMinutes(1), 50000, 3000, BY))).isEqualTo("START_NOT_FUTURE");
        policies.addDeliveryFee(now.plusDays(1), 70000, 3500, BY);
        assertThat(code(() -> policies.addDeliveryFee(now.plusDays(1), 70000, 3500, BY))).isEqualTo("SAME_START");
        long future = jdbc.queryForObject("SELECT delivery_fee_policy_id FROM delivery_fee_policy WHERE policy_start_at = ?", Long.class, now.plusDays(1));
        long started = jdbc.queryForObject("SELECT delivery_fee_policy_id FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1", Long.class);
        assertThat(code(() -> policies.deleteFuture("delivery-fee", started))).isEqualTo("POLICY_STARTED");
        policies.deleteFuture("delivery-fee", future);

        assertThat(code(() -> policies.addPayment("CARD", now.plusDays(1), 30, 1440, BY))).isEqualTo("DEPOSIT_ONLY_VA");
        assertThat(code(() -> policies.addPayment("VIRTUAL_ACCOUNT", now.plusDays(1), 30, null, BY))).isEqualTo("INVALID_DEPOSIT_MINUTES");
        assertThat(code(() -> policies.addPayment("NOPE", now.plusDays(1), 30, null, BY))).isEqualTo("INVALID_METHOD");
        policies.addPayment("VIRTUAL_ACCOUNT", now.plusDays(1), 60, 2880, BY);

        assertThat(code(() -> policies.addOrder(now.plusDays(1), 0, 30, 30, BY))).isEqualTo("INVALID_DAYS");
        policies.addOrder(now.plusDays(1), 10, 30, 30, BY);
        assertThat(((java.util.List<?>) policies.order().get("policies"))).isNotEmpty();
    }

    /** 추가배송비 지역은 같은 때 우편번호 범위가 겹치면 막고, 겹치지 않으면 더할 수 있는지 검사한다(조건 199). */
    @Test
    void 추가배송비_지역은_같은때_우편번호가_겹치면_막고_끝낸_뒤에는_더할수있음() {
        assertThat(code(() -> policies.addArea("거꾸로", "63999", "63000", 3000, null, null, BY))).isEqualTo("INVALID_POSTAL_RANGE");
        policies.addArea("시험섬", "99990", "99995", 4000, null, null, BY);
        assertThat(code(() -> policies.addArea("겹침", "99995", "99999", 5000, null, null, BY))).isEqualTo("AREA_OVERLAP");
        policies.addArea("옆", "99996", "99999", 5000, null, null, BY);   // 범위가 안 겹치면 괜찮음
        long id = jdbc.queryForObject("SELECT extra_delivery_fee_area_id FROM extra_delivery_fee_area WHERE area_name = '시험섬'", Long.class);
        assertThat(id).isPositive();
    }

    /** 끝이 없는 지역과는 나중에 시작하는 지역도 겹침으로 막고, 그 지역을 끝낸 뒤에는 새로 더할 수 있는지 검사한다. */
    @Test
    void 끝_없는_지역과는_나중_때도_겹침이고_끝내면_새로_더할수있음() {
        policies.addArea("시험섬2", "99980", "99985", 4000, null, null, BY);
        assertThat(code(() -> policies.addArea("나중2", "99984", "99986", 5000, now.plusDays(10), null, BY))).isEqualTo("AREA_OVERLAP");
        long id = jdbc.queryForObject("SELECT extra_delivery_fee_area_id FROM extra_delivery_fee_area WHERE area_name = '시험섬2'", Long.class);
        policies.endArea(id, now.plusDays(5), BY);
        policies.addArea("나중2", "99984", "99986", 5000, now.plusDays(10), null, BY);
        assertThat(code(() -> policies.endArea(id, now.minusDays(1), BY))).isEqualTo("INVALID_END");
    }
}
