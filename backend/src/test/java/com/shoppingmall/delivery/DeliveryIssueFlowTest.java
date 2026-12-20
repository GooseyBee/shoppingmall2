package com.shoppingmall.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.delivery.service.DeliveryIssueService;
import com.shoppingmall.delivery.service.DeliveryIssueService.DamagedLine;
import com.shoppingmall.delivery.service.DeliveryIssueService.IssueRequest;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.Line;
import com.shoppingmall.payment.FakeGateway;

/** 배송 문제·되돌아옴·다시 보냄 시험(5-18, D298). 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeliveryIssueFlowTest {

    @TestConfiguration
    static class FakeConfig {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired FakeGateway toss;
    @Autowired DeliveryService delivery;
    @Autowired DeliveryIssueService issues;

    static final long CJ = 1;
    static final long WORKER = 3L;
    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    int seq;

    @BeforeEach
    void setUp() throws Exception {
        toss.reset();
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    long variant(int stock) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZI" + (++seq) + System.nanoTime() % 100000, "문제시험" + seq, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,30000,'NONE')", pid, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, ?)", pid, "ZIV" + pid, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    String body(ResultActions ra) throws Exception {
        return ra.andReturn().getResponse().getContentAsString();
    }

    /** 결제한 주문상품 번호 */
    long paidItem(long variantId, int qty) throws Exception {
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":"
                + variantId + ",\"quantity\":" + qty + "}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}";
        long orderId = ((Number) JsonPath.read(body(call(post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
        String started = body(call(post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isCreated()));
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + JsonPath.read(started, "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(started, "$.amount") + "}").andExpect(status().isOk());
        return jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    long sent(long itemId, int qty) {
        long orderId = jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, itemId);
        long d = delivery.print(orderId, CJ, tracking(), List.of(new Line(itemId, qty)), WORKER);
        delivery.handOver(d, WORKER);
        return d;
    }

    String tracking() {
        return String.valueOf(800_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 99_999_999_999L));
    }

    int[] stock(long v) {
        var m = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ?", v);
        return new int[] {((Number) m.get("stock_quantity")).intValue(), ((Number) m.get("reserved_quantity")).intValue(), ((Number) m.get("held_quantity")).intValue()};
    }

    String dStatus(long d) {
        return jdbc.queryForObject("SELECT delivery_status_code FROM delivery WHERE delivery_id = ?", String.class, d);
    }

    String itemStatus(long it) {
        return jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_item_id = ?", String.class, it);
    }

    static IssueRequest issue(String type) {
        return new IssueRequest(type, null, null, null, null, null, null, null, null, null, null);
    }

    String code(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e.getCode();
        }
        return "OK";
    }

    @Test
    void 되돌아오면_창고에_더하고_상한것은_묶고_다시보내면_팔수있는개수에서_빼고_도착하면_배송완료() throws Exception {
        long v = variant(10), it = paidItem(v, 2);
        assertThat(code(() -> issues.returned(delivery.print(jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, it), CJ, tracking(),
                List.of(new Line(it, 1)), WORKER), null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");   // 출력 상태에서는 안 됨
        jdbc.update("DELETE FROM delivery_item WHERE order_item_id = ?", it);   // 위 실패 시험의 줄 정리(시험은 한 트랜잭션)
        jdbc.update("UPDATE product_variant SET stock_quantity = 10, reserved_quantity = 2 WHERE product_variant_id = ?", v);

        long d = sent(it, 2);
        assertThat(stock(v)).containsExactly(8, 0, 0);
        issues.add(d, issue("REFUSED"), WORKER);
        issues.returned(d, List.of(new DamagedLine(it, 1)), WORKER);
        assertThat(dStatus(d)).isEqualTo("RETURNED");
        assertThat(stock(v)).containsExactly(10, 0, 1);   // 창고 +2, 상한 1개는 묶임
        assertThat(jdbc.queryForList("SELECT stock_change_reason_code FROM stock_change_history WHERE product_variant_id = ? ORDER BY stock_change_id", String.class, v))
                .containsSubsequence(List.of("OUT", "DLV_BACK", "DFCT"));
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");   // 다시 보내거나 환불할 때까지 배송중

        long r = issues.resend(d, CJ, tracking(), WORKER);
        assertThat(stock(v)).containsExactly(8, 0, 1);   // 창고만 뺌, 잡아 둔 개수 그대로
        assertThat(jdbc.queryForObject("SELECT origin_delivery_id FROM delivery WHERE delivery_id = ?", Long.class, r)).isEqualTo(d);
        assertThat(jdbc.queryForObject("SELECT delivery_reason_code FROM delivery WHERE delivery_id = ?", String.class, r)).isEqualTo("RESEND");
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("ALREADY_RESENT");
        delivery.handOver(r, WORKER);
        delivery.complete(r, null, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("DELIVERED");
    }

    @Test
    void 분실은_문제를_남겨야_다시보낼수있고_다시보냄_송장을_취소하면_창고만_되돌림() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("NOT_RESENDABLE");
        issues.add(d, issue("LOST"), WORKER);
        long r = issues.resend(d, CJ, tracking(), WORKER);
        assertThat(stock(v)).containsExactly(8, 0, 0);
        delivery.cancel(r, "송장번호를 잘못 적음", WORKER);
        assertThat(stock(v)).containsExactly(9, 0, 0);   // 잡아 둔 개수는 늘지 않음
        assertThat(issues.resend(d, CJ, tracking(), WORKER)).isPositive();   // 취소했으니 다시 보낼 수 있음
    }

    @Test
    void 문제_고치기_규칙_청구먼저_해결엔_처리방법_해결뒤엔_못고침() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        assertThat(code(() -> issues.add(d, issue(null), WORKER))).isEqualTo("INVALID_ISSUE_TYPE");
        long i = issues.add(d, issue("DAMAGED"), WORKER);
        assertThat(code(() -> issues.update(i, new IssueRequest(null, null, "CARRIER", null, null, null, null, 30000, null, null, null), WORKER))).isEqualTo("CLAIM_FIRST");
        assertThat(code(() -> issues.update(i, new IssueRequest(null, null, "CARRIER", null, null, null, null, null, null, null, true), WORKER))).isEqualTo("HANDLING_REQUIRED");
        issues.update(i, new IssueRequest(null, null, "CARRIER", "CLAIM_ONLY", "택배사 배상", "경비실 확인", now.minusHours(2), 30000, 30000, now.minusHours(1), true), WORKER);
        var row = jdbc.queryForMap("SELECT * FROM delivery_issue WHERE delivery_issue_id = ?", i);
        assertThat(row.get("issue_resolved_at")).isNotNull();
        assertThat(row.get("compensation_received_amount")).isEqualTo(30000);
        assertThat(code(() -> issues.update(i, issue("DAMAGED"), WORKER))).isEqualTo("ISSUE_RESOLVED");
    }
}
