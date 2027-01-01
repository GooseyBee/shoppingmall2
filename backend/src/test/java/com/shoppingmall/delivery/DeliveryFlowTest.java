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

    /** 시험 동안 진짜 결제대행사 대신 가짜(FakeGateway)를 쓰게 하는 설정 */
    @TestConfiguration
    static class FakeConfig {
        /** 가짜 결제대행사를 만들어 진짜 대신 쓰도록 우선(@Primary) 등록함 */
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

    /** 시험마다 가짜 결제대행사의 기록과 설정을 처음 상태로 되돌림 */
    @BeforeEach
    void setUp() {
        toss.reset();
        com.shoppingmall.common.TestPolicies.pinTo2026(jdbc);   // 돌리는 날에 상관없이 2026년 정책으로
    }

    // ───────── 준비 ─────────

    /** 주어진 가격·재고로 판매 중인 시험 상품과 단품을 만들고 단품 번호를 돌려줌 */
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

    /** 손님 세션으로 요청을 보내는 도우미(JSON이 있으면 본문에 담음) */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    /** 응답 본문 글을 꺼내 돌려줌 */
    String body(ResultActions ra) throws Exception {
        return ra.andReturn().getResponse().getContentAsString();
    }

    /** 손님 user05로 로그인함 */
    void login() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    /** 받는 분 정보 JSON 글을 돌려줌 */
    String recipient() {
        return "{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}";
    }

    /** 단품을 수량만큼 카드 결제로 주문하고(201이어야 함) 주문 번호를 돌려줌 */
    long order(long variantId, int qty) throws Exception {
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\""
                + ",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}]"
                + ",\"recipient\":" + recipient() + "}";
        return ((Number) JsonPath.read(body(call(post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    /** 주문의 카드 결제를 시작하고 가짜 대행사로 승인까지 마침 */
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

    /** 주문의 첫 주문상품 번호를 돌려줌 */
    long item(long orderId) {
        return jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id LIMIT 1", Long.class, orderId);
    }

    /** 주문상품이 속한 주문 번호를 돌려줌 */
    long orderOf(long itemId) {
        return jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, itemId);
    }

    /** 주문상품의 지금 상태 코드를 돌려줌 */
    String itemStatus(long itemId) {
        return jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_item_id = ?", String.class, itemId);
    }

    /** 단품의 {재고, 잡아 둔 개수}를 돌려줌 */
    int[] stockAndReserved(long variantId) {
        var m = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity FROM product_variant WHERE product_variant_id = ?", variantId);
        return new int[] {((Number) m.get("stock_quantity")).intValue(), ((Number) m.get("reserved_quantity")).intValue()};
    }

    /** 겹치지 않는 숫자 12자리 시험용 송장번호를 만들어 돌려줌 */
    String tracking() {
        return String.valueOf(900_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 99_999_999_999L));
    }

    /** 주문상품을 수량만큼 CJ 택배로 송장 출력하고 배송 번호를 돌려줌 */
    long print(long itemId, int qty) {
        return delivery.print(orderOf(itemId), CJ, tracking(), List.of(new Line(itemId, qty)), WORKER);
    }

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 문제없으면 "OK"를 돌려주는 도우미 */
    String code(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e.getCode();
        }
        return "OK";
    }

    // ───────── 송장 출력(조건 157·165·167·174·175·243) ─────────

    /** 송장을 뽑으면 재고와 잡아 둔 개수가 빠지고, 받는 곳을 주문 주소에서 복사하며(송장번호는 숫자만), 출고 재고 기록이 남고 주문상품은 배송준비중 그대로여야 함. 고객 화면에도 송장이 보임 */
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

    /** 결제 전 주문·주문 수량 초과·사용하지 않는 택배사·숫자 아닌 송장번호·중복 송장번호·결제보류(조건 120)면 송장 출력을 막아야 함 */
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

    /** 송장을 뽑은 상품은 고객 취소·배송지 변경을 막고, 송장을 취소하면 재고가 돌아오고 사유가 남으며 다시 뽑거나 고객이 취소할 수 있어야 함(D299) */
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
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVOICE_PRINTED"));
        call(patch("/api/orders/" + orderId + "/address"), recipient())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVOICE_PRINTED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refund WHERE order_id = ?", Integer.class, orderId)).isZero();

        // 송장 취소: 창고·잡아 둔 개수 되돌림, OUT_CNCL, 고객 화면에서 사라짐
        delivery.cancel(d, "받는 분 주소를 잘못 골라 다시 뽑음", WORKER);
        assertThat(stockAndReserved(v)).containsExactly(10, 1);
        var row = jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ?", d);
        assertThat(row.get("delivery_status_code")).isEqualTo("CANCELED");
        assertThat(row.get("delivery_canceled_at")).isNotNull();
        assertThat(row.get("delivery_cancel_reason_content")).isEqualTo("받는 분 주소를 잘못 골라 다시 뽑음");   // D299
        assertThat(jdbc.queryForList("SELECT stock_change_reason_code FROM stock_change_history WHERE product_variant_id = ? ORDER BY stock_change_id",
                String.class, v)).containsExactly("OUT", "OUT_CNCL");
        call(get("/api/members/me/orders/" + orderId), null)
                .andExpect(jsonPath("$.deliveries", hasSize(0))).andExpect(jsonPath("$.cancelable").value(true));

        // 취소한 송장은 보낸 수량에 넣지 않으므로 다시 뽑을 수 있음
        long again = print(it, 1);
        delivery.cancel(again, "다시 뽑음", WORKER);
        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        assertThat(itemStatus(it)).isEqualTo("CANCELED");
        assertThat(stockAndReserved(v)).containsExactly(10, 0);
    }

    // ───────── 인계·배송완료(조건 160·164·168·170, DLV-07·19) ─────────

    /** 나눠 보낼 때 하나라도 넘기면 배송중, 모든 수량이 도착해야 배송완료가 되고, 넘긴 송장은 바로 취소할 수 없으며 상태 이력은 한 번씩만 남아야 함 */
    @Test
    void 나눠_보내면_하나라도_넘기면_배송중_모든수량이_도착해야_배송완료() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 2);
        long orderId = orderOf(it);

        long d1 = print(it, 1);
        delivery.handOver(d1, WORKER);
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");
        assertThat(code(() -> delivery.cancel(d1, "다시 뽑음", WORKER))).isEqualTo("NOT_CANCELABLE");   // 넘긴 뒤에는 바로 취소 못 함
        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isConflict());

        delivery.complete(d1, null, " 경비실 ", WORKER);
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
        delivery.complete(d2, null, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("DELIVERED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item_status_history WHERE order_item_id = ? "
                + "AND changed_status_code IN ('SHIPPING','DELIVERED')", Integer.class, it)).isEqualTo(2);   // 한 번씩만
        call(get("/api/members/me/orders/" + orderId), null).andExpect(jsonPath("$.deliveries", hasSize(2)));
    }

    /** 배송 상태 순서를 지켜야 함: 출력 상태에서 바로 배송완료 안 됨, 배송중을 다시 넘길 수 없음, 배송완료를 다시 할 수 없음 */
    @Test
    void 상태순서를_지킴_출력상태에서_배송완료_안됨_배송중을_다시_넘길수_없음() throws Exception {
        login();
        long v = variant(30000, 10);
        long it = paidItem(v, 1);
        long d = print(it, 1);
        assertThat(code(() -> delivery.complete(d, null, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        delivery.handOver(d, WORKER);
        assertThat(code(() -> delivery.handOver(d, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        delivery.complete(d, null, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("DELIVERED");
        assertThat(jdbc.queryForList("SELECT CONCAT(COALESCE(previous_status_code,'-'),'>',changed_status_code,':',change_actor_code) FROM order_item_status_history "
                + "WHERE order_item_id = ? ORDER BY order_item_status_history_id", String.class, it))
                .containsExactly("->PENDING:CUSTOMER", "PENDING>PREPARING:SYSTEM", "PREPARING>SHIPPING:ADMIN", "SHIPPING>DELIVERED:ADMIN");
        assertThat(code(() -> delivery.complete(d, null, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
    }

    // ───────── 구매확정(조건 39·83·191, ORD-09, 5-5 ★4·★5) ─────────

    /** 결제·송장 출력·인계·배송완료까지 마친 주문상품 번호를 돌려줌 */
    long delivered(long v) throws Exception {
        long it = paidItem(v, 1);
        long d = print(it, 1);
        delivery.handOver(d, WORKER);
        delivery.complete(d, null, null, WORKER);
        return it;
    }

    /** 손님은 배송완료된 상품만 직접 구매확정할 수 있고(이력에 CUSTOMER), 다른 사람 주문은 404여야 함 */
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

    /** 배송완료 뒤 정책 일수(7일)가 지나면 자동 구매확정되고, 반품 중이거나 기한 전이면 그대로이며, 반품을 철회하면 다음 작업 때 확정되어야 함 */
    @Test
    void 배송완료_뒤_정책일수가_지나면_자동_구매확정_반품중이거나_기한전이면_그대로() throws Exception {
        login();
        long v = variant(30000, 10);
        long old = delivered(v), returning = delivered(v), recent = delivered(v);
        // 정책 7일(TestPolicies가 고정한 2026-07-01 주문정책). 배송완료 이력 일시를 7일 1분 전으로 옮김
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

    // ───────── 관리자 송장 처리(5-8) ─────────

    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    MockHttpSession admin;
    long adminId;

    /** 시험용 관리자로 로그인. role: 1 전체 관리, 2 상품, 3 상담, 4 출고 */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        adminId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        admin = new MockHttpSession();
        asAdmin(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(body(asAdmin(get("/api/admin/auth/two-factor/setup"), null)), "$.secret");
        asAdmin(post("/api/admin/auth/two-factor"), "{\"code\":\"" + com.shoppingmall.admin.service.Totp.code(secret,
                com.shoppingmall.admin.service.Totp.step(java.time.Instant.now().getEpochSecond())) + "\"}").andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 관리자 세션으로 요청을 보내고(JSON이 있으면 본문에 담음), 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions asAdmin(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 관리자 출고대상 목록을 그 주문의 주문번호로 찾아 부름(200이어야 함) */
    ResultActions shippable(long orderId) throws Exception {
        return asAdmin(get("/api/admin/shippable-orders?orderNumber=" + jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, orderId)), null)
                .andExpect(status().isOk());
    }

    /** 관리자 화면 API로 주문상품을 수량만큼 송장 출력하는 요청을 보냄 */
    ResultActions print(long orderId, long itemId, int qty, String tracking) throws Exception {
        return asAdmin(post("/api/admin/deliveries"), "{\"orderId\":" + orderId + ",\"carrierId\":1,\"trackingNumber\":\"" + tracking
                + "\",\"items\":[{\"orderItemId\":" + itemId + ",\"quantity\":" + qty + "}]}");
    }

    /** 배송의 지금 상태 코드를 돌려줌 */
    String deliveryStatus(long d) {
        return jdbc.queryForObject("SELECT delivery_status_code FROM delivery WHERE delivery_id = ?", String.class, d);
    }

    /** 지금 시험 관리자의 가장 최근 접속기록 한 줄을 돌려줌 */
    java.util.Map<String, Object> lastLog() {
        return jdbc.queryForMap("SELECT * FROM admin_access_log WHERE admin_id = ? ORDER BY admin_access_log_id DESC LIMIT 1", adminId);
    }

    /** 주문 결제의 요청·승인 일시를 주어진 시각으로 바꿈 */
    void paidAt(long orderId, String at) {
        jdbc.update("UPDATE payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "SET p.payment_requested_at = ?, p.payment_approved_at = ? WHERE pc.order_id = ?", at, at, orderId);
    }

    /** 관리자 출고대상에는 보낼 것이 남은 결제된 주문만 결제일부터 3영업일 기한과 함께 보이고, 결제보류·재고대기는 빠지며 다 보내면 사라져야 함(D257) */
    @Test
    void 관리자_출고대상은_보낼것이_남은_주문만_결제일부터_3영업일_기한과_함께_보임() throws Exception {
        login();
        long v = variant(30000, 10);
        long unpaid = order(v, 1), it = paidItem(v, 2), o = orderOf(it);
        admin("tship", 4);
        shippable(unpaid).andExpect(jsonPath("$.total").value(0));

        paidAt(o, "2026-12-24 15:00:00");   // 목요일. 25일 성탄절, 26~27일 주말을 건너뜀
        shippable(o).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.rows[0].dueDate").value("2026-12-30"))
                .andExpect(jsonPath("$.rows[0].remaining").value(2)).andExpect(jsonPath("$.rows[0].partlySent").value(false));
        assertThat(lastLog()).containsEntry("admin_menu_code", "DELIVERY").containsEntry("admin_task_code", "VIEW").containsEntry("target_quantity", 1);
        String num = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, o);
        // 기한 지난 것만 보기: 아직 기한 전이면 빠짐(◆ 2026-12-27). 시험을 돌리는 날에 상관없게 결제일을 지금으로 바꿔서 확인
        paidAt(o, LocalDateTime.now().withNano(0).toString().replace('T', ' '));
        asAdmin(get("/api/admin/shippable-orders?late=true&orderNumber=" + num), null).andExpect(jsonPath("$.total").value(0));
        paidAt(o, "2026-11-20 10:00:00");
        shippable(o).andExpect(jsonPath("$.rows[0].dueDate").value("2026-11-25")).andExpect(jsonPath("$.rows[0].late").value(true));
        asAdmin(get("/api/admin/shippable-orders?late=true&orderNumber=" + num), null).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.rows[0].late").value(true));

        // 결제보류면 빠지고 몇 건인지만 보임. 주소로 바로 열어도 뽑을 수 없음
        int held = JsonPath.read(body(shippable(o)), "$.heldCount");
        jdbc.update("INSERT INTO payment_hold (payment_id, held_at, hold_worker_id, hold_reason_content) SELECT p.payment_id, NOW(), 3, '시험' FROM payment p "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? AND p.payment_status_code = 'PAID'", o);
        shippable(o).andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.heldCount").value(held + 1));
        asAdmin(get("/api/admin/shippable-orders/" + o), null).andExpect(jsonPath("$.held").value(true));
        print(o, it, 1, tracking()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_HELD"));
        jdbc.update("UPDATE payment_hold h JOIN payment p ON p.payment_id = h.payment_id JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "SET h.hold_released_at = NOW(), h.release_worker_id = 3, h.release_reason_content = '시험' WHERE pc.order_id = ?", o);

        // 재고대기는 빠짐(D257)
        jdbc.update("UPDATE order_item SET order_item_status_code = 'BACKORDERED' WHERE order_item_id = ?", it);
        shippable(o).andExpect(jsonPath("$.total").value(0));
        jdbc.update("UPDATE order_item SET order_item_status_code = 'PREPARING' WHERE order_item_id = ?", it);

        // 1개만 보내면 남은 1개로 계속 보이고, 다 보내면 사라짐
        print(o, it, 1, tracking()).andExpect(status().isOk());
        shippable(o).andExpect(jsonPath("$.rows[0].remaining").value(1));
        print(o, it, 1, tracking()).andExpect(status().isOk());
        shippable(o).andExpect(jsonPath("$.total").value(0));
    }

    /** 관리자가 송장을 뽑고 넘기고 도착일시를 적으면 작업자와 접속기록이 남고, 목록은 이름을 가리며, 앞날·넘기기 전 도착일시는 막아야 함 */
    @Test
    void 관리자가_송장을_뽑고_넘기고_도착일시를_적으면_작업자와_접속기록이_남음() throws Exception {
        login();
        long v = variant(30000, 10), it = paidItem(v, 1), o = orderOf(it);
        admin("tship", 4);
        asAdmin(get("/api/admin/shippable-orders/" + o), null).andExpect(jsonPath("$.recipientName").value("받는분"))
                .andExpect(jsonPath("$.baseAddress").value("서울 중구 세종대로 1")).andExpect(jsonPath("$.items[0].remaining").value(1));
        assertThat(lastLog()).containsEntry("data_subject_type_code", "ORDER").containsEntry("data_subject_id", o);
        String t = tracking();
        long d = ((Number) JsonPath.read(body(print(o, it, 1, t).andExpect(status().isOk())), "$.deliveryId")).longValue();
        assertThat(lastLog()).containsEntry("admin_task_code", "EDIT").containsEntry("data_subject_id", o);
        assertThat(jdbc.queryForObject("SELECT worker_id FROM delivery WHERE delivery_id = ?", Long.class, d)).isEqualTo(adminId);

        // 목록은 이름을 가리고 전화·주소가 없음. 상세에서만 모두 보임
        String list = body(asAdmin(get("/api/admin/deliveries?trackingNumber=" + t), null).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.rows[0].recipientName").value("받*분")));
        assertThat(list).doesNotContain("01012345678").doesNotContain("세종대로").doesNotContain("v1:");
        asAdmin(get("/api/admin/deliveries/" + d), null).andExpect(jsonPath("$.recipientMobilePhone").value("01012345678"))
                .andExpect(jsonPath("$.lookupUrl").value(endsWith("/" + t))).andExpect(jsonPath("$.workerLoginId").value("tship"));

        asAdmin(post("/api/admin/deliveries/hand-over"), "{\"deliveryIds\":[" + d + "]}").andExpect(jsonPath("$.handedOver").value(1));
        jdbc.update("UPDATE delivery SET tracking_printed_at = NOW() - INTERVAL 3 DAY, carrier_handover_at = NOW() - INTERVAL 2 DAY WHERE delivery_id = ?", d);
        String yesterday = now.minusDays(1).truncatedTo(java.time.temporal.ChronoUnit.MINUTES).toString();
        for (String bad : List.of(now.plusDays(1).toString(), now.minusDays(5).toString()))   // 앞날, 넘기기 전
            asAdmin(post("/api/admin/deliveries/complete"), "{\"deliveryIds\":[" + d + "],\"completedAt\":\"" + bad + "\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_COMPLETED_AT"));
        asAdmin(post("/api/admin/deliveries/complete"), "{\"deliveryIds\":[" + d + "],\"completedAt\":\"" + yesterday + "\",\"receivePlace\":\"경비실\"}").andExpect(status().isOk());
        var row = jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ?", d);
        assertThat(row.get("delivery_completed_at")).isEqualTo(LocalDateTime.parse(yesterday));
        assertThat(row.get("receive_place")).isEqualTo("경비실");
        assertThat(jdbc.queryForObject("SELECT worker_id FROM order_item_status_history WHERE order_item_id = ? AND changed_status_code = 'DELIVERED'", Long.class, it)).isEqualTo(adminId);
        assertThat((String) lastLog().get("lookup_condition_content")).contains("배송완료").contains(String.valueOf(d));
        // 자동 구매확정은 도착일이 아니라 처리한 때부터 셈(5-5 ★5)
        assertThat(jdbc.queryForObject("SELECT status_changed_at > NOW() - INTERVAL 1 MINUTE FROM order_item_status_history WHERE order_item_id = ? AND changed_status_code = 'DELIVERED'",
                Boolean.class, it)).isTrue();
    }

    /** 택배사에 넘긴 바로 그 분(같은 분)을 도착일시로 적어도 배송완료가 되어야 함 */
    @Test
    void 넘긴_바로_그_분을_도착일시로_적어도_됨() throws Exception {
        login();
        long it = paidItem(variant(30000, 10), 1), d = print(it, 1);
        delivery.handOver(d, WORKER);
        delivery.complete(d, LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES), null, WORKER);
        assertThat(deliveryStatus(d)).isEqualTo("DELIVERED");
    }

    /** 여러 장을 한 번에 처리할 때 하나라도 안 되면 모두 안 되고 어느 송장인지 알려 주며, 받는 곳 한 개 제한·개수 초과·빈 목록·없는 송장도 막아야 함 */
    @Test
    void 여러장은_하나라도_안되면_모두_안되고_어느_송장인지_알려줌() throws Exception {
        login();
        long v = variant(30000, 10);
        long a = print(paidItem(v, 1), 1), b = print(paidItem(v, 1), 1), c = print(paidItem(v, 1), 1);
        delivery.cancel(c, "다시 뽑음", WORKER);
        String canceled = jdbc.queryForObject("SELECT tracking_number FROM delivery WHERE delivery_id = ?", String.class, c);
        // 시험은 바깥 트랜잭션 하나라 되돌리기까지는 볼 수 없음(5-8: 서버를 켜서 확인함)
        long e = print(paidItem(v, 1), 1);
        assertThatThrownBy(() -> delivery.handOverAll(List.of(e, c), WORKER)).hasMessageContaining(canceled).hasMessageContaining("모두 처리하지 않았습니다");
        assertThat(deliveryStatus(e)).isEqualTo("PRINTED");   // 주문 순서로 처리하므로 c에서 멈춤
        delivery.handOverAll(List.of(b, a, a), WORKER);
        assertThat(code(() -> delivery.completeAll(List.of(a, b), null, "경비실", WORKER))).isEqualTo("RECEIVE_PLACE_ONE");
        delivery.completeAll(List.of(a, b), null, null, WORKER);
        assertThat(deliveryStatus(a) + deliveryStatus(b)).isEqualTo("DELIVEREDDELIVERED");
        assertThat(code(() -> delivery.handOverAll(java.util.stream.LongStream.rangeClosed(1, 51).boxed().toList(), WORKER))).isEqualTo("TOO_MANY");
        assertThat(code(() -> delivery.handOverAll(List.of(), WORKER))).isEqualTo("NO_DELIVERY");
        assertThat(code(() -> delivery.handOverAll(List.of(-1L), WORKER))).isEqualTo("DELIVERY_NOT_FOUND");
    }

    /** 회수 송장은 여기서 배송완료 처리를 못 하고, 창고 개수가 모자라거나 잡아 둔 개수가 맞지 않으면 송장 출력을 막아야 함 */
    @Test
    void 회수송장은_여기서_처리_못하고_창고개수가_모자라면_안내함() throws Exception {
        assertThat(code(() -> delivery.complete(26, null, null, WORKER))).isEqualTo("NOT_FIRST_DELIVERY");   // 예시: 배송중인 회수 송장
        login();
        long v = variant(30000, 10), it = paidItem(v, 2);
        jdbc.update("UPDATE product_variant SET stock_quantity = 1 WHERE product_variant_id = ?", v);   // 실사로 줄어듦(D254)
        assertThat(code(() -> print(it, 2))).isEqualTo("OUT_OF_STOCK");
        // 시험은 바깥 트랜잭션 하나라 실패한 출력의 줄이 남음(서버에서는 되돌려짐). 그래서 다른 주문상품으로 봄
        jdbc.update("UPDATE product_variant SET stock_quantity = 10 WHERE product_variant_id = ?", v);
        long it2 = paidItem(v, 2);
        jdbc.update("UPDATE product_variant SET reserved_quantity = 1 WHERE product_variant_id = ?", v);
        assertThat(code(() -> print(it2, 2))).isEqualTo("RESERVED_MISMATCH");
    }

    /** 송장 취소는 사유를 꼭 적어야 하고 상세에 보이며, 취소가 아닐 때 사유·취소일시를 넣거나 취소인데 사유를 비우면 DB 검사로 막아야 함(조건 160, D299) */
    @Test
    void 송장_취소는_사유를_꼭_적어야_하고_상세에_보임() throws Exception {
        login();
        long it = paidItem(variant(30000, 10), 1), d = print(it, 1);
        admin("tcan1", 1);
        asAdmin(post("/api/admin/deliveries/" + d + "/cancel"), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANCEL_REASON_REQUIRED"));
        asAdmin(post("/api/admin/deliveries/" + d + "/cancel"), "{\"reasonContent\":\"  \"}").andExpect(jsonPath("$.code").value("CANCEL_REASON_REQUIRED"));
        assertThat(deliveryStatus(d)).isEqualTo("PRINTED");
        asAdmin(post("/api/admin/deliveries/" + d + "/cancel"), "{\"reasonContent\":\" 받는 분 주소를 잘못 골라 다시 뽑음 \"}").andExpect(status().isOk());
        asAdmin(get("/api/admin/deliveries/" + d), null).andExpect(jsonPath("$.cancelReason").value("받는 분 주소를 잘못 골라 다시 뽑음"));
        // 조건 160(D299): 취소가 아니면 사유를 넣을 수 없음, 취소인데 비우면 안 됨
        long d2 = print(paidItem(variant(30000, 10), 1), 1);
        assertThatThrownBy(() -> jdbc.update("UPDATE delivery SET delivery_cancel_reason_content = '잘못' WHERE delivery_id = ?", d2)).hasMessageContaining("ck_delivery_status_dates");
        assertThatThrownBy(() -> jdbc.update("UPDATE delivery SET delivery_cancel_reason_content = NULL WHERE delivery_id = ?", d)).hasMessageContaining("ck_delivery_status_dates");
        // 취소일시도 취소일 때만(조건 160, 6단계 4에서 맞춤)
        assertThatThrownBy(() -> jdbc.update("UPDATE delivery SET delivery_canceled_at = NOW() WHERE delivery_id = ?", d2)).hasMessageContaining("ck_delivery_status_dates");
    }

    /** 배송 권한이 보기뿐이면(상담) 넘기기·취소를 못 하고, 권한이 없으면(상품) 보지도 못하며 거절 기록이 남고, 손님은 401이어야 함 */
    @Test
    void 배송_권한이_보기뿐이면_처리_못하고_없으면_보지도_못함() throws Exception {
        login();
        long it = paidItem(variant(30000, 10), 1), d = print(it, 1);
        admin("tcs1", 3);
        asAdmin(get("/api/admin/deliveries/" + d), null).andExpect(status().isOk());
        asAdmin(post("/api/admin/deliveries/hand-over"), "{\"deliveryIds\":[" + d + "]}").andExpect(status().isForbidden());
        asAdmin(post("/api/admin/deliveries/" + d + "/cancel"), "{\"reasonContent\":\"주소 잘못\"}").andExpect(status().isForbidden());
        assertThat(deliveryStatus(d)).isEqualTo("PRINTED");
        admin("tprod", 2);
        asAdmin(get("/api/admin/deliveries"), null).andExpect(status().isForbidden());
        assertThat(lastLog()).containsEntry("is_access_denied", true).containsEntry("admin_menu_code", "DELIVERY");
        call(get("/api/admin/deliveries"), null).andExpect(status().isUnauthorized());   // 손님
    }

    /** 택배사를 등록할 때 같은 코드·잘못된 조회 주소는 막고, 사용을 끄면 새 송장에 그 택배사를 못 골라야 함 */
    @Test
    void 택배사를_등록하고_사용을_끄면_새_송장에_못_고름() throws Exception {
        admin("tship", 4);
        String ok = "{\"name\":\"시험택배\",\"providerCode\":\"ZZTEST\",\"lookupUrl\":\"https://example.com/{tracking_number}\",\"used\":true}";
        long c = ((Number) JsonPath.read(body(asAdmin(post("/api/admin/carriers"), ok).andExpect(status().isOk())), "$.carrierId")).longValue();
        asAdmin(post("/api/admin/carriers"), ok).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_PROVIDER_CODE"));
        for (String url : List.of("javascript:alert(1)//{tracking_number}", "https://example.com/"))
            asAdmin(put("/api/admin/carriers/" + c), ok.replace("https://example.com/{tracking_number}", url)).andExpect(jsonPath("$.code").value("INVALID_LOOKUP_URL"));
        asAdmin(put("/api/admin/carriers/" + c), ok.replace("true", "false")).andExpect(status().isOk());
        login();
        long it = paidItem(variant(30000, 10), 1);
        assertThat(code(() -> delivery.print(orderOf(it), c, tracking(), List.of(new Line(it, 1)), WORKER))).isEqualTo("INVALID_CARRIER");
        asAdmin(put("/api/admin/carriers/-1"), ok.replace("ZZTEST", "ZZTEST2")).andExpect(status().isNotFound());
    }
}
