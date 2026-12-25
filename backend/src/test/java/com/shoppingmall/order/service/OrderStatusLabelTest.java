package com.shoppingmall.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 주문 목록의 상태 표시(설계 되짚기 5번, 알릴 것 68) */
class OrderStatusLabelTest {

    private final Map<String, String> names = Map.of("SHIPPING", "배송중", "CANCELED", "취소");

    /** 상태 코드와 개수를 번갈아 받아 순서를 지키는 Map으로 만든다. */
    private static LinkedHashMap<String, Integer> counts(Object... kv) {
        var m = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return m;
    }

    /** 주문상품이 모두 같은 상태면 개수 없이 상태 이름만 보여 주는지 검사한다. */
    @Test
    void 모두_같은_상태면_상태_이름만() {
        assertThat(OrderService.statusLabel(counts("SHIPPING", 3), names, "개")).isEqualTo("배송중");
        assertThat(OrderService.statusLabel(counts("SHIPPING", 2), names, "건")).isEqualTo("배송중");
    }

    /** 상태가 섞이면 손님 화면은 "개"(수량), 관리자 화면은 "건"(줄 수)으로 상태별 개수를 보여 주는지 검사한다. */
    @Test
    void 섞이면_손님은_수량_개_관리자는_줄수_건() {
        assertThat(OrderService.statusLabel(counts("SHIPPING", 3, "CANCELED", 1), names, "개")).isEqualTo("배송중 3개 · 취소 1개");
        assertThat(OrderService.statusLabel(counts("SHIPPING", 1, "CANCELED", 1), names, "건")).isEqualTo("배송중 1건 · 취소 1건");
    }
}
