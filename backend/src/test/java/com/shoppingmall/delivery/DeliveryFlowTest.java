package com.shoppingmall.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.*;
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
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.Line;
import com.shoppingmall.order.service.OrderJobs;
import com.shoppingmall.payment.FakeGateway;

/**
 * 배송 시험(5-5). 송장 출력·취소·인계·배송완료는 API가 없어(5-5 ★1) 서비스를 바로 부른다.
 * 결제는 가짜 대행사. @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeliveryFlowTest {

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
    @Autowired OrderJobs orderJobs;

    static final long CJ = 1, UNUSED_CARRIER = 3;   // 예시 데이터: 1 사용, 3 사용 안 함
    static final Long WORKER = 3L;
    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    int seq = 0;

    @BeforeEach
    void setUp() {
        toss.reset();
    }

    // ───────── 준비 ─────────

    long variant(int price, int stock) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZD" + (++seq) + System.nanoTime() % 100000, "배송시험" + seq, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')",
                pid, now.minusDays(1), price);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) "
                + "VALUES (?, 'BK', 'M', ?, ?)", pid, "ZDV" + pid, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    String body(ResultActions ra) throws Exception {
        return ra.andReturn().getResponse().getContentAsString();
    }

    void login() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    String recipient() {
        return "{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}";
    }

    long order(long variantId, int qty) throws Exception {
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\""
                + ",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}]"
                + ",\"recipient\":" + recipient() + "}";
        return ((Number) JsonPath.read(body(call(post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    void pay(long orderId) throws Exception {
        String started = body(call(post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"CARD\"}")
                .andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}")
                .andExpect(status().isOk());
    }

    /** 결제까지 마친 주문의 주문상품 번호 */
    long paidItem(long variantId, int qty) throws Exception {
        long id = order(variantId, qty);
        pay(id);
        return item(id);
    }

    long item(long orderId) {
        return jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id LIMIT 1", Long.class, orderId);
    }

    long orderOf(long itemId) {
        return jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, itemId);
    }

    String itemStatus(long itemId) {
        return jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_item_id = ?", String.class, itemId);
    }

    int[] stockAndReserved(long variantId) {
        var m = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity FROM product_variant WHERE product_variant_id = ?", variantId);
        return new int[] {((Number) m.get("stock_quantity")).intValue(), ((Number) m.get("reserved_quantity")).intValue()};
    }

    String tracking() {
        return String.valueOf(900_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 99_999_999_999L));
    }

    long print(long itemId, int qty) {
        return delivery.print(orderOf(itemId), CJ, tracking(), List.of(new Line(itemId, qty)), WORKER);
    }

    String code(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e.getCode();
        }
        return "OK";
    }

    // ───────── 송장 출력(조건 157·165·167·174·175·243) ─────────

    @Test
    void 송장을_뽑으면_재고와_잡아둔개수를_빼고_받는곳을_복사하며_주문상품은_배송준비중_그대로() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 2);
        long orderId = orderOf(it);
        assertThat(stockAndReserved(v)).containsExactly(10, 2);

        long d = delivery.print(orderId, CJ, "1234-5678 9012", List.of(new Line(it, 2)), WORKER);

        assertThat(stockAndReserved(v)).containsExactly(8, 0);
        var row = jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ?", d);
        assertThat(row.get("tracking_number")).isEqualTo("123456789012");   // 하이픈·빈칸을 지움(◆)
        assertThat(row.get("delivery_reason_code")).isEqualTo("FIRST");
        assertThat(row.get("delivery_status_code")).isEqualTo("PRINTED");
        var addr = jdbc.queryForMap("SELECT * FROM order_address WHERE order_id = ?", orderId);
        for (String c : List.of("recipient_name", "recipient_mobile_phone_number", "postal_code", "base_address"))
            assertThat(row.get(c)).as(c).isEqualTo(addr.get(c));
        var di = jdbc.queryForMap("SELECT * FROM delivery_item WHERE delivery_id = ?", d);
        assertThat(((Number) di.get("sent_product_variant_id")).longValue()).isEqualTo(v);
        assertThat(((Number) di.get("delivery_quantity")).intValue()).isEqualTo(2);
        var sc = jdbc.queryForMap("SELECT * FROM stock_change_history WHERE product_variant_id = ?", v);
        assertThat(sc.get("stock_change_reason_code")).isEqualTo("OUT");
        assertThat(((Number) sc.get("stock_change_quantity")).intValue()).isEqualTo(-2);
        assertThat(((Number) sc.get("order_id")).longValue()).isEqualTo(orderId);
        assertThat(itemStatus(it)).isEqualTo("PREPARING");

        // 고객 화면: 송장과 조회 주소(DLV-06)
        call(get("/api/members/me/orders/" + orderId), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveries", hasSize(1)))
                .andExpect(jsonPath("$.deliveries[0].trackingNumber").value("123456789012"))
                .andExpect(jsonPath("$.deliveries[0].statusCode").value("PRINTED"))
                .andExpect(jsonPath("$.deliveries[0].lookupUrl").value(endsWith("/123456789012")))
                .andExpect(jsonPath("$.deliveries[0].items[0].quantity").value(2));
    }

    @Test
    void 송장출력_막는_경우_결제전_주문수량초과_사용안하는택배사_숫자아닌송장번호_중복송장번호_결제보류() throws Exception {
        login();
        long v = variant(30000, 10);
        long unpaid = order(v, 1);
        assertThat(code(() -> delivery.print(unpaid, CJ, tracking(), List.of(new Line(item(unpaid), 1)), WORKER))).isEqualTo("NOT_SHIPPABLE");

        long it = paidItem(v, 2);
        long orderId = orderOf(it);
        assertThat(code(() -> print(it, 3))).isEqualTo("OVER_ORDER_QUANTITY");
        assertThat(code(() -> delivery.print(orderId, UNUSED_CARRIER, tracking(), List.of(new Line(it, 1)), WORKER))).isEqualTo("INVALID_CARRIER");
        assertThat(code(() -> delivery.print(orderId, CJ, "CJ12345", List.of(new Line(it, 1)), WORKER))).isEqualTo("INVALID_TRACKING_NUMBER");

        String t = tracking();
        delivery.print(orderId, CJ, t, List.of(new Line(it, 1)), WORKER);
        assertThat(code(() -> print(it, 2))).isEqualTo("OVER_ORDER_QUANTITY");   // 1개 보냈으니 남은 것은 1개
        assertThat(code(() -> delivery.print(orderId, CJ, t, List.of(new Line(it, 1)), WORKER))).isEqualTo("DUPLICATE_TRACKING_NUMBER");

        // 결제보류 중이면 출고하지 않음(결제 조건 120)
        long payId = jdbc.queryForObject("SELECT p.payment_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND p.payment_status_code = 'PAID'", Long.class, orderId);
        jdbc.update("INSERT INTO payment_hold (payment_id, held_at, hold_worker_id, hold_reason_content) VALUES (?, NOW(), 3, '시험 보류')", payId);
        assertThat(code(() -> print(it, 1))).isEqualTo("PAYMENT_HELD");
    }

    // ───────── 송장 뽑은 뒤·인계 전의 고객 취소·배송지 변경(5-5 ★3) ─────────

    @Test
    void 송장을_뽑은_상품은_고객취소와_배송지변경을_막고_송장을_취소하면_되돌리고_다시_취소할수_있음() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 1);
        long orderId = orderOf(it);
        long d = print(it, 1);

        call(get("/api/members/me/orders/" + orderId), null)
                .andExpect(jsonPath("$.cancelable").value(false)).andExpect(jsonPath("$.addressChangeable").value(false));
        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESIGN_NEEDED"));
        call(patch("/api/orders/" + orderId + "/address"), recipient())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESIGN_NEEDED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refund WHERE order_id = ?", Integer.class, orderId)).isZero();

        // 송장 취소: 창고·잡아 둔 개수 되돌림, OUT_CNCL, 고객 화면에서 사라짐
        delivery.cancel(d, WORKER);
        assertThat(stockAndReserved(v)).containsExactly(10, 1);
        var row = jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ?", d);
        assertThat(row.get("delivery_status_code")).isEqualTo("CANCELED");
        assertThat(row.get("delivery_canceled_at")).isNotNull();
        assertThat(jdbc.queryForList("SELECT stock_change_reason_code FROM stock_change_history WHERE product_variant_id = ? ORDER BY stock_change_id",
                String.class, v)).containsExactly("OUT", "OUT_CNCL");
        call(get("/api/members/me/orders/" + orderId), null)
                .andExpect(jsonPath("$.deliveries", hasSize(0))).andExpect(jsonPath("$.cancelable").value(true));

        // 취소한 송장은 보낸 수량에 넣지 않으므로 다시 뽑을 수 있음
        long again = print(it, 1);
        delivery.cancel(again, WORKER);
        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        assertThat(itemStatus(it)).isEqualTo("CANCELED");
        assertThat(stockAndReserved(v)).containsExactly(10, 0);
    }

    // ───────── 인계·배송완료(조건 160·164·168·170, DLV-07·19) ─────────

    @Test
    void 나눠_보내면_하나라도_넘기면_배송중_모든수량이_도착해야_배송완료() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 2);
        long orderId = orderOf(it);

        long d1 = print(it, 1);
        delivery.handOver(d1, WORKER);
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");
        assertThat(code(() -> delivery.cancel(d1, WORKER))).isEqualTo("NOT_CANCELABLE");   // 넘긴 뒤에는 바로 취소 못 함
        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isConflict());

        delivery.complete(d1, " 경비실 ", WORKER);
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");   // 1개만 도착
        var r1 = jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ?", d1);
        assertThat(r1.get("delivery_status_code")).isEqualTo("DELIVERED");
        assertThat(r1.get("delivery_completed_actor_code")).isEqualTo("ADMIN");
        assertThat(r1.get("receive_place")).isEqualTo("경비실");
        assertThat(r1.get("carrier_handover_at")).isNotNull();

        // 나머지 1개: 배송중이어도 덜 보낸 수량은 송장을 뽑을 수 있음(DLV-02)
        long d2 = print(it, 1);
        assertThat(code(() -> print(it, 1))).isEqualTo("OVER_ORDER_QUANTITY");
        delivery.handOver(d2, WORKER);
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");
        delivery.complete(d2, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("DELIVERED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item_status_history WHERE order_item_id = ? "
                + "AND changed_status_code IN ('SHIPPING','DELIVERED')", Integer.class, it)).isEqualTo(2);   // 한 번씩만
        call(get("/api/members/me/orders/" + orderId), null).andExpect(jsonPath("$.deliveries", hasSize(2)));
    }

    @Test
    void 상태순서를_지킴_출력상태에서_배송완료_안됨_배송중을_다시_넘길수_없음() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 1);
        long d = print(it, 1);
        assertThat(code(() -> delivery.complete(d, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        delivery.handOver(d, WORKER);
        assertThat(code(() -> delivery.handOver(d, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        delivery.complete(d, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("DELIVERED");
        assertThat(jdbc.queryForList("SELECT CONCAT(COALESCE(previous_status_code,'-'),'>',changed_status_code,':',change_actor_code) FROM order_item_status_history "
                + "WHERE order_item_id = ? ORDER BY order_item_status_history_id", String.class, it))
                .containsExactly("->PENDING:CUSTOMER", "PENDING>PREPARING:SYSTEM", "PREPARING>SHIPPING:ADMIN", "SHIPPING>DELIVERED:ADMIN");
        assertThat(code(() -> delivery.complete(d, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
    }

    // ───────── 구매확정(조건 39·83·191, ORD-09, 5-5 ★4·★5) ─────────

    long delivered(long v) throws Exception {
        long it = paidItem(v, 1);
        long d = print(it, 1);
        delivery.handOver(d, WORKER);
        delivery.complete(d, null, WORKER);
        return it;
    }

    @Test
    void 손님이_직접_구매확정_배송완료된_상품만() throws Exception {
        login();
        long v = variant(30000, 10);
        long preparing = paidItem(v, 1);
        call(post("/api/orders/" + orderOf(preparing) + "/items/" + preparing + "/confirm"), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_CONFIRMABLE"));

        long it = delivered(v);
        call(post("/api/orders/" + orderOf(it) + "/items/" + it + "/confirm"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].statusCode").value("CONFIRMED"));
        assertThat(jdbc.queryForObject("SELECT change_actor_code FROM order_item_status_history WHERE order_item_id = ? "
                + "AND changed_status_code = 'CONFIRMED'", String.class, it)).isEqualTo("CUSTOMER");

        // 다른 사람 주문은 404
        session = new MockHttpSession();
        call(post("/api/orders/" + orderOf(it) + "/items/" + it + "/confirm"), null).andExpect(status().isNotFound());
    }

    @Test
    void 배송완료_뒤_정책일수가_지나면_자동_구매확정_반품중이거나_기한전이면_그대로() throws Exception {
        login();
        long v = variant(30000, 10);
        long old = delivered(v), returning = delivered(v), recent = delivered(v);
        // 정책 7일(주문일시 2026-12의 주문정책). 배송완료 이력 일시를 7일 1분 전으로 옮김
        for (long it : List.of(old, returning))
            jdbc.update("UPDATE order_item_status_history SET status_changed_at = NOW(6) - INTERVAL 7 DAY - INTERVAL 1 MINUTE "
                    + "WHERE order_item_id = ? AND changed_status_code = 'DELIVERED'", it);
        jdbc.update("UPDATE order_item_status_history SET status_changed_at = NOW(6) - INTERVAL 7 DAY + INTERVAL 1 MINUTE "
                + "WHERE order_item_id = ? AND changed_status_code = 'DELIVERED'", recent);
        jdbc.update("INSERT INTO return_request (order_id, return_request_type_code, return_reason_code, responsibility_code, "
                + "request_actor_code) VALUES (?, 'RETURN', 'DEFECT', 'SELLER', 'CUSTOMER')", orderOf(returning));
        long rr = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO return_item (return_request_id, order_item_id, return_request_quantity) VALUES (?,?,1)", rr, returning);

        orderJobs.confirmDelivered();

        assertThat(itemStatus(old)).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT change_actor_code FROM order_item_status_history WHERE order_item_id = ? "
                + "AND changed_status_code = 'CONFIRMED'", String.class, old)).isEqualTo("SYSTEM");
        assertThat(itemStatus(returning)).isEqualTo("DELIVERED");
        assertThat(itemStatus(recent)).isEqualTo("DELIVERED");

        // 반품을 철회하면 다음 작업 때 확정
        jdbc.update("UPDATE return_request SET return_request_status_code = 'REVOKED', return_request_revoked_at = NOW() WHERE return_request_id = ?", rr);
        orderJobs.confirmDelivered();
        assertThat(itemStatus(returning)).isEqualTo("CONFIRMED");
    }
}
