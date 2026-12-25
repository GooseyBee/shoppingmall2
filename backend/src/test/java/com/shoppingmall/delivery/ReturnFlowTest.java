package com.shoppingmall.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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
import com.shoppingmall.delivery.service.ReturnService;
import com.shoppingmall.delivery.service.ReturnService.Inspect;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.Line;
import com.shoppingmall.payment.FakeGateway;

/** 반품·교환 시험(5-20). 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReturnFlowTest {

    /** 가짜 결제 대행사(FakeGateway)를 진짜 대신 쓰도록 바꿔 끼우는 시험용 설정. */
    @TestConfiguration
    static class FakeConfig {
        /** 시험에서 쓸 가짜 대행사를 만든다. 진짜보다 먼저 쓰이게 한다(@Primary). */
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
    @Autowired ReturnService returns;

    static final long CJ = 1;
    static final long WORKER = 3L;
    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    int seq;

    /** 시험마다 가짜 대행사를 처음으로 되돌리고 시험 회원(user05)으로 로그인한다. */
    @BeforeEach
    void setUp() throws Exception {
        toss.reset();
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    /** 30,000원짜리 시험 상품과 단품(검정·M)을 재고 수와 함께 넣고 단품 번호를 돌려준다. */
    long variant(int stock) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZI" + (++seq) + System.nanoTime() % 100000, "문제시험" + seq, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,30000,'NONE')", pid, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, ?)", pid, "ZIV" + pid, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 같은 로그인 세션으로 요청을 보낸다. json이 있으면 본문으로 붙인다. */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    /** 응답 본문을 글자로 꺼낸다. */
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

    /** 주문상품을 송장 출력하고 택배사에 인계한 뒤 배송 번호를 돌려준다. */
    long sent(long itemId, int qty) {
        long orderId = jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, itemId);
        long d = delivery.print(orderId, CJ, tracking(), List.of(new Line(itemId, qty)), WORKER);
        delivery.handOver(d, WORKER);
        return d;
    }

    /** 시험용 12자리 송장번호를 아무렇게나 만든다. */
    String tracking() {
        return String.valueOf(800_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 99_999_999_999L));
    }

    /** 단품의 [재고, 예약, 묶음(보류)] 수량을 돌려준다. */
    int[] stock(long v) {
        var m = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ?", v);
        return new int[] {((Number) m.get("stock_quantity")).intValue(), ((Number) m.get("reserved_quantity")).intValue(), ((Number) m.get("held_quantity")).intValue()};
    }

    /** 배송 상태 코드를 읽어 온다. */
    String dStatus(long d) {
        return jdbc.queryForObject("SELECT delivery_status_code FROM delivery WHERE delivery_id = ?", String.class, d);
    }

    /** 주문상품 상태 코드를 읽어 온다. */
    String itemStatus(long it) {
        return jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_item_id = ?", String.class, it);
    }

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 아니면 "OK"를 돌려준다. */
    String code(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e.getCode();
        }
        return "OK";
    }

    /** 같은 상품의 다른 사이즈 단품 */
    long otherSize(long v, String size, int stock) {
        long pid = jdbc.queryForObject("SELECT product_id FROM product_variant WHERE product_variant_id = ?", Long.class, v);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', ?, ?, ?)", pid, size, "ZIV" + pid + size, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 배송완료까지 */
    long delivered(long it, int qty) {
        long d = sent(it, qty);
        delivery.complete(d, null, null, WORKER);
        return jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, it);
    }

    static String pickup = "{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}";

    /** 반품·교환을 신청하고 반품요청 번호를 돌려준다. exchange는 교환받을 단품, images는 사진 주소 목록(JSON). */
    long ask(long orderId, String type, String reason, long it, int qty, Long exchange, String images) throws Exception {
        String json = "{\"typeCode\":\"" + type + "\",\"reasonCode\":\"" + reason + "\",\"items\":[{\"orderItemId\":" + it + ",\"quantity\":" + qty
                + (exchange == null ? "" : ",\"exchangeProductVariantId\":" + exchange) + "}],\"pickup\":" + pickup + (images == null ? "" : ",\"imageUrls\":" + images) + "}";
        return ((Number) JsonPath.read(body(call(post("/api/orders/" + orderId + "/returns"), json).andExpect(status().isCreated())), "$.returnRequestId")).longValue();
    }

    /** 반품·교환을 신청해 보고 응답의 오류 코드를 돌려준다(막혀야 하는 경우를 볼 때 씀). */
    String askCode(long orderId, String type, String reason, long it, int qty, Long exchange, String images) throws Exception {
        String json = "{\"typeCode\":\"" + type + "\",\"reasonCode\":\"" + reason + "\",\"items\":[{\"orderItemId\":" + it + ",\"quantity\":" + qty
                + (exchange == null ? "" : ",\"exchangeProductVariantId\":" + exchange) + "}],\"pickup\":" + pickup + (images == null ? "" : ",\"imageUrls\":" + images) + "}";
        return JsonPath.read(body(call(post("/api/orders/" + orderId + "/returns"), json)), "$.code");
    }

    /** 반품요청 상태 코드를 읽어 온다. */
    String rStatus(long id) {
        return jdbc.queryForObject("SELECT return_request_status_code FROM return_request WHERE return_request_id = ?", String.class, id);
    }

    /**
     * 변심으로 일부를 반품하면 반품 배송비와 처음 배송비를 빼고 돌려주는지 검사한다.
     * 재고는 도착 때 묶였다가 검수 합격 때 풀리고, 진행 중에는 구매확정·회수 뒤 철회가 막히는지도 본다.
     */
    @Test
    void 변심으로_일부를_반품하면_반품배송비와_처음배송비를_빼고_돌려주고_재고는_도착에_묶였다가_합격에_풀림() throws Exception {
        long v = variant(10), it = paidItem(v, 2);   // 30,000원 × 2 = 무료 배송
        long orderId = delivered(it, 2);
        var opt = body(call(get("/api/orders/" + orderId + "/return-options"), null).andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(opt, "$.items[0].quantity")).isEqualTo(2);
        long id = ask(orderId, "RETURN", "CHANGE_OF_MIND", it, 1, null, null);
        int fee = jdbc.queryForObject("SELECT return_delivery_fee_amount FROM return_request WHERE return_request_id = ?", Integer.class, id);
        assertThat(fee).isGreaterThan(0);
        assertThat(jdbc.queryForObject("SELECT responsibility_code FROM return_request WHERE return_request_id = ?", String.class, id)).isEqualTo("CUSTOMER");
        // 진행 중에는 구매확정 안 됨(조건 191)
        call(post("/api/orders/" + orderId + "/items/" + it + "/confirm"), null).andExpect(status().isConflict());

        returns.accept(id, CJ, tracking(), WORKER);
        assertThat(rStatus(id)).isEqualTo("PICKING_UP");
        call(post("/api/orders/" + orderId + "/returns/" + id + "/revoke"), null).andExpect(status().isConflict());   // 회수 뒤 철회 안 됨(188)
        int[] before = stock(v);
        // 화면처럼 분까지만 보냄: 신청·회수접수와 같은 분이어도 받아 줌
        returns.arrived(id, java.time.LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES), WORKER);
        assertThat(stock(v)).containsExactly(before[0] + 1, before[1], before[2] + 1);   // RTN +1/+1
        returns.inspect(id, List.of(new Inspect(it, "PASS", null, null)), WORKER);
        assertThat(stock(v)).containsExactly(before[0] + 1, before[1], before[2]);       // RTN_OK 0/−1
        var out = returns.complete(id, null, null, null, WORKER);
        assertThat(rStatus(id)).isEqualTo("COMPLETED");
        assertThat(out).containsKey("refund");
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE return_request_id = ?", id);
        int base = jdbc.queryForObject("SELECT base_delivery_fee_amount FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1", Integer.class);
        assertThat(((Number) rf.get("return_delivery_fee_deduction_amount")).intValue()).isEqualTo(fee);
        assertThat(((Number) rf.get("initial_delivery_fee_deduction_amount")).intValue()).isEqualTo(base);
        assertThat(((Number) rf.get("refund_amount")).intValue()).isEqualTo(30000 - fee - base);
        // 1개만 돌려받아 줄이 나뉨: RETURNED 1개, 원래 줄 DELIVERED 1개
        assertThat(jdbc.queryForList("SELECT order_item_status_code FROM order_item WHERE order_id = ? ORDER BY order_item_id", String.class, orderId))
                .containsExactly("DELIVERED", "RETURNED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM return_request_status_history WHERE return_request_id = ?", Integer.class, id)).isEqualTo(5);
    }

    /** 사이즈 교환은 왕복 배송비를 내야 접수되고, 새 단품을 잡아 뒀다가 교환품 송장에서 빼는지 검사한다. */
    @Test
    void 사이즈_교환은_왕복배송비를_내야_받아주고_새단품을_잡아뒀다가_교환품_송장에서_뺌() throws Exception {
        long m = variant(10), it = paidItem(m, 1);
        long l = otherSize(m, "L", 5);
        long orderId = delivered(it, 1);
        assertThat(askCode(orderId, "EXCHANGE", "CHANGE_OF_MIND", it, 1, l, null)).isEqualTo("INVALID_EXCHANGE_REASON");
        assertThat(askCode(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, m, null)).isEqualTo("INVALID_EXCHANGE_VARIANT");   // 같은 단품은 안 됨(194)
        long id = ask(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, l, null);
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE return_request_id = ?", String.class, id)).isEqualTo("PENDING");
        assertThat(code(() -> returns.accept(id, CJ, tracking(), WORKER))).isEqualTo("EXCHANGE_FEE_UNPAID");
        String started = body(call(post("/api/orders/" + orderId + "/returns/" + id + "/fee-payment"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isCreated()));
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + JsonPath.read(started, "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(started, "$.amount") + "}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE return_request_id = ?", String.class, id)).isEqualTo("PAID");
        int[] lb = stock(l);
        returns.accept(id, CJ, tracking(), WORKER);
        assertThat(stock(l)[1]).isEqualTo(lb[1] + 1);   // 잡아 둠(245)
        returns.arrived(id, null, WORKER);
        returns.inspect(id, List.of(new Inspect(it, "PASS", null, null)), WORKER);
        assertThat(code(() -> returns.complete(id, null, null, null, WORKER))).isEqualTo("EXCHANGE_TRACKING_REQUIRED");
        var out = returns.complete(id, CJ, tracking(), null, WORKER);
        long send = ((Number) out.get("exchangeDeliveryId")).longValue();
        assertThat(jdbc.queryForObject("SELECT delivery_reason_code FROM delivery WHERE delivery_id = ?", String.class, send)).isEqualTo("EXCHANGE");
        assertThat(jdbc.queryForObject("SELECT sent_product_variant_id FROM delivery_item WHERE delivery_id = ?", Long.class, send)).isEqualTo(l);
        assertThat(stock(l)).containsExactly(lb[0] - 1, lb[1], lb[2]);   // 풀고 창고에서 뺌(D255)
        assertThat(itemStatus(it)).isEqualTo("EXCHANGED");
    }

    /** 교환품 재고가 모자라면 "기다리는 중"으로 보이고, 재입고되면 풀리는지 검사한다. */
    @Test
    void 교환품_재고가_모자라면_기다리는_중으로_보이고_재입고되면_풀림() throws Exception {
        long m = variant(10), it = paidItem(m, 1);
        long l = otherSize(m, "L", 5);
        long orderId = delivered(it, 1);
        long id = ask(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, l, null);
        java.util.function.Supplier<Boolean> waiting = () -> returns.forOrder(orderId).stream()
                .filter(r -> ((Number) r.get("returnRequestId")).longValue() == id).findFirst().map(r -> (Boolean) r.get("exchangeWaiting")).orElseThrow();
        assertThat(waiting.get()).isFalse();

        jdbc.update("UPDATE product_variant SET stock_quantity = reserved_quantity + held_quantity WHERE product_variant_id = ?", l);   // 다른 손님이 다 사 감
        assertThat(waiting.get()).isTrue();
        assertThat(((Number) returns.detail(id).get("exchange_waiting")).intValue()).isEqualTo(1);
        @SuppressWarnings("unchecked")
        var rows = (List<Map<String, Object>>) returns.list("EXCHANGE_WAITING", 1).get("rows");
        assertThat(rows).extracting(r -> ((Number) r.get("return_request_id")).longValue()).contains(id);

        jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + 1 WHERE product_variant_id = ?", l);   // 재입고
        assertThat(waiting.get()).isFalse();
    }

    /** 반품 신청 기한·불량 사진 필수·철회·거절(사유 필수)·검수 불합격분 반송이 규칙대로 되는지 검사한다. */
    @Test
    void 기한_사진_철회_거절_불합격반송() throws Exception {
        long v = variant(10), it = paidItem(v, 2);
        long orderId = delivered(it, 2);
        assertThat(askCode(orderId, "RETURN", "DEFECT", it, 1, null, null)).isEqualTo("RETURN_IMAGE_REQUIRED");   // RFD-03
        assertThat(askCode(orderId, "RETURN", "CHANGE_OF_MIND", it, 3, null, null)).isEqualTo("INVALID_QUANTITY");
        // 철회(188)
        long a = ask(orderId, "RETURN", "CHANGE_OF_MIND", it, 1, null, null);
        call(post("/api/orders/" + orderId + "/returns/" + a + "/revoke"), null).andExpect(status().isOk());
        assertThat(rStatus(a)).isEqualTo("REVOKED");
        // 거절(189), 사유 필수
        long b = ask(orderId, "RETURN", "CHANGE_OF_MIND", it, 1, null, null);
        assertThat(code(() -> returns.reject(b, " ", WORKER))).isEqualTo("REASON_REQUIRED");
        returns.reject(b, "착용 흔적이 있다고 안내함", WORKER);
        assertThat(rStatus(b)).isEqualTo("REJECTED");
        // 불량: 우리 책임 → 배송비 0, 검수 불합격 1개는 반송(RTN_BACK)
        long c = ask(orderId, "RETURN", "DEFECT", it, 2, null, "[\"https://img.example.com/d1.jpg\"]");
        assertThat(jdbc.queryForObject("SELECT return_delivery_fee_amount FROM return_request WHERE return_request_id = ?", Integer.class, c)).isZero();
        returns.accept(c, CJ, tracking(), WORKER);
        int[] before = stock(v);
        returns.arrived(c, null, WORKER);
        assertThat(code(() -> returns.inspect(c, List.of(new Inspect(it, "PARTIAL", 1, null)), WORKER))).isEqualTo("REJECT_REASON_REQUIRED");
        returns.inspect(c, List.of(new Inspect(it, "PARTIAL", 1, "고객 부주의 파손")), WORKER);
        assertThat(stock(v)).containsExactly(before[0] + 2, before[1], before[2] + 2);   // 불량은 합격해도 묶어 둠(◆)
        assertThat(code(() -> returns.complete(c, null, null, null, WORKER))).isEqualTo("BACK_TRACKING_REQUIRED");
        returns.complete(c, CJ, null, tracking(), WORKER);
        assertThat(stock(v)).containsExactly(before[0] + 1, before[1], before[2] + 1);   // 반송 −1/−1
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery WHERE return_request_id = ? AND delivery_reason_code = 'RETURN_BACK'", Integer.class, c)).isEqualTo(1);
        // 기한(187): 배송완료가 8일 전이면 변심 신청 안 됨
        jdbc.update("UPDATE order_item_status_history SET status_changed_at = ? WHERE changed_status_code = 'DELIVERED' AND order_item_id IN (SELECT order_item_id FROM order_item WHERE order_id = ?)",
                now.minusDays(30), orderId);
        long left = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ? AND order_item_status_code = 'DELIVERED' LIMIT 1", Long.class, orderId);
        assertThat(askCode(orderId, "RETURN", "CHANGE_OF_MIND", left, 1, null, null)).isEqualTo("RETURN_PERIOD_OVER");
    }

    /** 반품을 끝까지. 환불 줄을 돌려줌 */
    Map<String, Object> finish(long id, long it, int qty) {
        returns.accept(id, CJ, tracking(), WORKER);
        returns.arrived(id, null, WORKER);
        returns.inspect(id, List.of(new Inspect(it, "PASS", null, null)), WORKER);
        returns.complete(id, null, null, null, WORKER);
        return jdbc.queryForMap("SELECT * FROM refund WHERE return_request_id = ?", id);
    }

    /** Map에서 숫자 값을 꺼내 int로 돌려준다. */
    static int num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).intValue();
    }

    /** 나눠서 모두 반품하면 앞에서 뺀 처음 배송비를 돌려줘, 한꺼번에 반품한 것과 같은 금액이 되는지 검사한다. */
    @Test
    void 나눠서_모두_반품하면_앞에서_뺀_처음배송비를_돌려줘_한꺼번에_반품한_것과_같음() throws Exception {
        long v = variant(10);
        // 한꺼번에
        long whole = paidItem(v, 2), o1 = delivered(whole, 2);
        var one = finish(ask(o1, "RETURN", "CHANGE_OF_MIND", whole, 2, null, null), whole, 2);
        int fee = num(one, "return_delivery_fee_deduction_amount");
        // 1개씩 두 번: 두 번째에 남은 상품이 없음
        long part = paidItem(v, 2), o2 = delivered(part, 2);
        var a = finish(ask(o2, "RETURN", "CHANGE_OF_MIND", part, 1, null, null), part, 1);
        int initial = num(a, "initial_delivery_fee_deduction_amount");
        assertThat(initial).isGreaterThan(0);
        var b = finish(ask(o2, "RETURN", "CHANGE_OF_MIND", part, 1, null, null), part, 1);
        assertThat(num(b, "delivery_fee_refund_amount")).isEqualTo(initial);
        assertThat(num(b, "initial_delivery_fee_deduction_amount")).isZero();
        // 반품 배송비(두 번 냄)를 빼면 같고, 낸 돈을 넘지 않음
        assertThat(num(a, "refund_amount") + num(b, "refund_amount") + 2 * fee).isEqualTo(num(one, "refund_amount") + fee).isEqualTo(60000);
        // 마지막이 가게 탓이어도 앞에서 뺀 처음 배송비를 돌려줌
        long mix = paidItem(v, 2), o3 = delivered(mix, 2);
        var c = finish(ask(o3, "RETURN", "CHANGE_OF_MIND", mix, 1, null, null), mix, 1);
        var d = finish(ask(o3, "RETURN", "DEFECT", mix, 1, null, "[\"https://img.example.com/d.jpg\"]"), mix, 1);
        assertThat(num(c, "refund_amount") + num(d, "refund_amount")).isEqualTo(60000 - fee);
    }

    /** 구매확정 뒤에는 불량만, 배송완료 뒤 3개월까지만 반품되는지 검사한다. */
    @Test
    void 구매확정_뒤에는_불량만_3개월까지_반품됨() throws Exception {
        long v = variant(10), it = paidItem(v, 1), orderId = delivered(it, 1);
        call(post("/api/orders/" + orderId + "/items/" + it + "/confirm"), null).andExpect(status().isOk());
        assertThat(itemStatus(it)).isEqualTo("CONFIRMED");
        var opt = body(call(get("/api/orders/" + orderId + "/return-options"), null));
        assertThat((Boolean) JsonPath.read(opt, "$.items[0].confirmed")).isTrue();
        String photo = "[\"https://img.example.com/d.jpg\"]";
        assertThat(askCode(orderId, "RETURN", "CHANGE_OF_MIND", it, 1, null, null)).isEqualTo("CONFIRMED_ITEM");
        assertThat(askCode(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, otherSize(v, "L", 5), null)).isEqualTo("CONFIRMED_ITEM");
        // 배송완료가 3개월보다 앞이면 불량도 안 되고 신청 화면에도 없음
        jdbc.update("UPDATE order_item_status_history SET status_changed_at = ? WHERE changed_status_code = 'DELIVERED' AND order_item_id = ?", now.minusMonths(3).minusDays(1), it);
        assertThat(askCode(orderId, "RETURN", "DEFECT", it, 1, null, photo)).isEqualTo("RETURN_PERIOD_OVER");
        assertThat((Integer) JsonPath.read(body(call(get("/api/orders/" + orderId + "/return-options"), null)), "$.items.length()")).isZero();
        jdbc.update("UPDATE order_item_status_history SET status_changed_at = ? WHERE changed_status_code = 'DELIVERED' AND order_item_id = ?", now.minusMonths(2), it);
        var refund = finish(ask(orderId, "RETURN", "DEFECT", it, 1, null, photo), it, 1);
        assertThat(num(refund, "return_delivery_fee_deduction_amount")).isZero();
        assertThat(itemStatus(it)).isEqualTo("RETURNED");
        assertThat(jdbc.queryForObject("SELECT previous_status_code FROM order_item_status_history WHERE order_item_id = ? AND changed_status_code = 'RETURNED'", String.class, it)).isEqualTo("CONFIRMED");
    }

    /** 그 주문의 적립금 이력 중 한 종류의 금액 합계를 돌려준다. */
    int pointSum(long orderId, String type) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE order_id = ? AND point_change_type_code = ?", Integer.class, orderId, type);
    }

    /** 구매확정 뒤 반품하면 확정 때 준 적립금의 그 몫을 되돌리고, 잔액이 모자라면 잔액까지만 빼는지 검사한다. */
    @Test
    void 구매확정_뒤_반품하면_확정때_준_적립금의_그_몫을_되돌리고_모자라면_잔액까지만() throws Exception {
        String photo = "[\"https://img.example.com/d.jpg\"]";
        // 1) 2개 중 1개만 불량 반품: 나눈 줄 몫(300원)만 되돌림, 같은 줄을 두 번 되돌리지 않음
        long v = variant(10), it = paidItem(v, 2), orderId = delivered(it, 2);
        jdbc.update("UPDATE order_item SET expected_product_point_amount = 0, expected_member_point_amount = 600 WHERE order_item_id = ?", it);
        long member = jdbc.queryForObject("SELECT member_id FROM orders WHERE order_id = ?", Long.class, orderId);
        call(post("/api/orders/" + orderId + "/items/" + it + "/confirm"), null).andExpect(status().isOk());
        assertThat(pointSum(orderId, "EARN")).isEqualTo(600);
        int before = jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ?", Integer.class, member);
        finish(ask(orderId, "RETURN", "DEFECT", it, 1, null, photo), it, 1);
        assertThat(pointSum(orderId, "EARN_CNCL")).isEqualTo(-300);
        assertThat(jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ?", Integer.class, member)).isEqualTo(before - 300);
        long split = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE origin_order_item_id = ?", Long.class, it);
        assertThat(jdbc.queryForObject("SELECT order_item_id FROM point_history WHERE order_id = ? AND point_change_type_code = 'EARN_CNCL'", Long.class, orderId)).isEqualTo(split);

        // 2) 이미 다 쓴 적립금이면 0까지만 빼고 반품은 그대로 끝남
        long it2 = paidItem(v, 1), o2 = delivered(it2, 1);
        jdbc.update("UPDATE order_item SET expected_product_point_amount = 0, expected_member_point_amount = 500 WHERE order_item_id = ?", it2);
        call(post("/api/orders/" + o2 + "/items/" + it2 + "/confirm"), null).andExpect(status().isOk());
        int bal = jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ?", Integer.class, member);
        jdbc.update("UPDATE member SET point_balance_amount = 200 WHERE member_id = ?", member);   // 적립금을 써 버린 것처럼
        finish(ask(o2, "RETURN", "DEFECT", it2, 1, null, photo), it2, 1);
        assertThat(itemStatus(it2)).isEqualTo("RETURNED");
        assertThat(pointSum(o2, "EARN_CNCL")).isEqualTo(-200);
        assertThat(jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ?", Integer.class, member)).isZero();
        assertThat(jdbc.queryForObject("SELECT point_change_reason_content FROM point_history WHERE order_id = ? AND point_change_type_code = 'EARN_CNCL'", String.class, o2)).contains("300원은 못 뺌");
        assertThat(bal).isPositive();
    }

    /** 교환 왕복 배송비를 기한까지 내지 않으면 저절로 교환이 철회되고, 새 단품에 잡아 둔 것도 풀리는지 검사한다. */
    @Test
    void 교환_왕복배송비를_기한까지_안_내면_저절로_교환이_끝나고_새단품_잡아둔것도_풀림() throws Exception {
        long m = variant(10), it = paidItem(m, 1);
        long l = otherSize(m, "L", 5);
        long orderId = delivered(it, 1);
        int[] before = stock(l);
        long id = ask(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, l, null);
        long c = jdbc.queryForObject("SELECT payment_collection_id FROM payment_collection WHERE return_request_id = ?", Long.class, id);
        // 기한 전에는 그대로
        assertThat(returns.expireExchangeFees()).isZero();
        jdbc.update("UPDATE payment_collection SET created_at = ?, collection_due_at = ? WHERE payment_collection_id = ?",
                LocalDateTime.now().minusDays(4), LocalDateTime.now().minusMinutes(1), c);   // 기한 지남(6단계 3)
        assertThat(returns.expireExchangeFees()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT return_request_status_code FROM return_request WHERE return_request_id = ?", String.class, id)).isEqualTo("REVOKED");
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE payment_collection_id = ?", String.class, c)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT change_reason_code FROM return_request_status_history WHERE return_request_id = ? ORDER BY 1 DESC LIMIT 1",
                String.class, id)).isEqualTo("OVERDUE");
        assertThat(stock(l)).containsExactly(before);   // 새 단품에 잡아 둔 것이 있었다면 풀림
        assertThat(returns.expireExchangeFees()).isZero();   // 두 번 돌려도 한 번만
        // 끝난 뒤 손님은 다시 교환을 신청할 수 있음
        assertThat(ask(orderId, "EXCHANGE", "SIZE_COLOR", it, 1, l, null)).isPositive();
    }
}
