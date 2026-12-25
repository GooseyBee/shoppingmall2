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
    @Autowired DeliveryIssueService issues;
    @Autowired com.shoppingmall.order.service.OrderService orders;
    @Autowired com.shoppingmall.common.crypto.CryptoService crypto;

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

    /** 문제 종류만 채운 배송 문제 요청을 만든다. */
    static IssueRequest issue(String type) {
        return new IssueRequest(type, null, null, null, null, null, null, null, null, null, null);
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

    /**
     * 배송이 되돌아오면 창고에 더하고 상한 것은 묶으며, 다시 보내면 창고에서만 빼고 도착하면 배송완료가 되는지 검사한다.
     * 출력 상태에서는 되돌아옴 처리가 막히고, 같은 송장을 두 번 다시 보낼 수 없는지도 본다.
     */
    @Test
    void 되돌아오면_창고에_더하고_상한것은_묶고_다시보내면_팔수있는개수에서_빼고_도착하면_배송완료() throws Exception {
        long v = variant(10), it = paidItem(v, 2);
        assertThat(code(() -> issues.returned(delivery.print(jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, it), CJ, tracking(),
                List.of(new Line(it, 1)), WORKER), null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");   // 출력 상태에서는 안 됨
        jdbc.update("DELETE FROM delivery_item WHERE order_item_id = ?", it);   // 위 실패 시험의 줄 정리(시험은 한 트랜잭션)
        jdbc.update("UPDATE product_variant SET stock_quantity = 10, reserved_quantity = 2 WHERE product_variant_id = ?", v);

        long d = sent(it, 2);
        assertThat(stock(v)).containsExactly(8, 0, 0);
        issues.add(d, issue("DAMAGED"), WORKER);   // 수취거부면 왕복 배송비를 먼저 받아야 함(조건 182, 아래 시험). 여기는 재고 흐름만 봄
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

    /** 분실은 문제를 남기고 분실로 확정해야 다시 보낼 수 있고, 다시 보냄 송장을 취소하면 창고 수만 되돌리는지 검사한다(D306). */
    @Test
    void 분실은_문제를_남겨야_다시보낼수있고_다시보냄_송장을_취소하면_창고만_되돌림() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("NOT_RESENDABLE");
        assertThat(code(() -> issues.lost(d, WORKER))).isEqualTo("LOST_ISSUE_REQUIRED");
        issues.add(d, issue("LOST"), WORKER);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("NOT_RESENDABLE");   // 분실로 확정한 뒤에만(D306)
        issues.lost(d, WORKER);
        assertThat(dStatus(d)).isEqualTo("LOST");
        assertThat(code(() -> delivery.complete(d, null, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        long r = issues.resend(d, CJ, tracking(), WORKER);
        assertThat(stock(v)).containsExactly(8, 0, 0);
        delivery.cancel(r, "송장번호를 잘못 적음", WORKER);
        assertThat(stock(v)).containsExactly(9, 0, 0);   // 잡아 둔 개수는 늘지 않음
        assertThat(issues.resend(d, CJ, tracking(), WORKER)).isPositive();   // 취소했으니 다시 보낼 수 있음
    }

    /** 배송 문제 고치기 규칙(배상 청구가 먼저, 해결하려면 처리 방법 필요, 해결 뒤에는 못 고침)을 검사한다. */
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

    /** 택배사 책임으로 처리 방법을 적은 배송 문제 수정 요청을 만든다. resolved가 참이면 해결로 적는다. */
    static IssueRequest handled(String how, boolean resolved) {
        return new IssueRequest(null, null, "CARRIER", how, "처리함", "못 찾는다고 함", null, null, null, null, resolved);
    }

    /** 이 시험에서 만든 단품의 창고 개수 = 처음 10개 + 이력 합 */
    void sameAsHistory(long v) {
        assertThat(stock(v)[0]).isEqualTo(10 + jdbc.queryForObject("SELECT COALESCE(SUM(stock_change_quantity),0) FROM stock_change_history WHERE product_variant_id = ?", Integer.class, v));
    }

    /** 분실한 상자가 다시 보낸 뒤 창고로 돌아오면 되돌아옴이 되고, 또 다시 보낼 수는 없는지 검사한다. */
    @Test
    void 분실한_상자가_다시보낸_뒤_창고로_돌아오면_되돌아옴이_되고_또_보낼수는_없음() throws Exception {
        long v = variant(10), it = paidItem(v, 2), d = sent(it, 2);
        issues.add(d, issue("LOST"), WORKER);
        issues.lost(d, WORKER);
        long r = issues.resend(d, CJ, tracking(), WORKER);
        assertThat(stock(v)).containsExactly(6, 0, 0);
        issues.returned(d, List.of(new DamagedLine(it, 1)), WORKER);
        assertThat(dStatus(d)).isEqualTo("RETURNED");
        assertThat(stock(v)).containsExactly(8, 0, 1);
        sameAsHistory(v);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("ALREADY_RESENT");
        assertThat(code(() -> issues.returned(d, null, WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        assertThat(dStatus(r)).isEqualTo("PRINTED");
    }

    /** 분실한 상자가 뒤늦게 고객에게 가서 그냥 드리면 배송완료가 되고 창고 수는 그대로인지 검사한다. */
    @Test
    void 분실한_상자가_뒤늦게_고객에게_가서_그냥_드리면_배송완료_창고는_그대로() throws Exception {
        long v = variant(10), it = paidItem(v, 2), d = sent(it, 1);   // 2개 가운데 1개만 보냄
        assertThat(code(() -> issues.giveAway(d, null, "이유", WORKER))).isEqualTo("INVALID_DELIVERY_STATUS");
        long i = issues.add(d, issue("LOST"), WORKER);
        issues.lost(d, WORKER);
        long r = issues.resend(d, CJ, tracking(), WORKER);
        issues.update(i, handled("RESEND", true), WORKER);
        int[] before = stock(v);
        assertThat(code(() -> issues.giveAway(d, null, " ", WORKER))).isEqualTo("HANDLING_CONTENT_REQUIRED");
        issues.giveAway(d, null, "회수비가 더 듦", WORKER);
        assertThat(dStatus(d)).isEqualTo("DELIVERED");
        assertThat(stock(v)).containsExactly(before);
        // 앞 처리(다시 보냄)는 그대로 두고 새 줄로
        assertThat(jdbc.queryForList("SELECT handling_method_code FROM delivery_issue WHERE delivery_id = ? ORDER BY delivery_issue_id", String.class, d)).containsExactly("RESEND", "NONE");
        delivery.handOver(r, WORKER);
        delivery.complete(r, null, null, WORKER);
        assertThat(itemStatus(it)).isEqualTo("SHIPPING");   // 같은 1개를 두 번 받은 것이라 나머지 1개는 아직
    }

    /** 배송완료인데 못 받았다고 해서 분실로 적으면 상태는 그대로 두고 다시 보내며, 상자가 돌아오면 창고에 한 번만 더하는지 검사한다(조건 181). */
    @Test
    void 배송완료인데_못받아_분실로_적으면_상태는_그대로_다시보내고_상자가_돌아오면_한번만_더함() throws Exception {
        long v = variant(10), it = paidItem(v, 1), d = sent(it, 1);
        delivery.complete(d, null, null, WORKER);
        long n = issues.add(d, issue("NOT_RECEIVED"), WORKER);
        assertThat(code(() -> issues.update(n, new IssueRequest(null, null, null, "NONE", null, null, null, null, null, null, true), WORKER))).isEqualTo("CARRIER_CHECK_REQUIRED");   // 조건 181
        assertThat(code(() -> issues.boxArrived(d, null, WORKER))).isEqualTo("LOST_ISSUE_REQUIRED");
        long i = issues.add(d, issue("LOST"), WORKER);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("NOT_RESENDABLE");
        issues.update(i, handled("RESEND", true), WORKER);
        issues.resend(d, CJ, tracking(), WORKER);
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("ALREADY_RESENT");
        assertThat(dStatus(d)).isEqualTo("DELIVERED");
        assertThat(stock(v)).containsExactly(8, 0, 0);
        issues.boxArrived(d, null, WORKER);   // 해결한 문제여도 됨
        assertThat(stock(v)).containsExactly(9, 0, 0);
        assertThat(dStatus(d)).isEqualTo("DELIVERED");
        issues.add(d, issue("LOST"), WORKER);   // 분실 줄을 또 만들어도 두 번 더하지 못함
        assertThat(code(() -> issues.boxArrived(d, null, WORKER))).isEqualTo("BOX_ALREADY_ARRIVED");
        sameAsHistory(v);
    }

    /** 다시 보냄으로 적고 보내기 전에 그냥 드리면, 그 뒤에는 다시 보낼 수 없는지 검사한다. */
    @Test
    void 다시_보냄으로_적고_보내기_전에_그냥_드리면_그_뒤에는_다시_보낼수_없음() throws Exception {
        long v = variant(10), it = paidItem(v, 1), d = sent(it, 1);
        long untouched = issues.add(d, issue("LOST"), WORKER);   // 처리를 적지 않은 앞줄이 남아 있어도
        long i = issues.add(d, issue("LOST"), WORKER);
        issues.lost(d, WORKER);
        issues.update(i, handled("RESEND", false), WORKER);
        issues.giveAway(d, null, "회수비가 더 듦", WORKER);
        assertThat(untouched).isLessThan(i);
        assertThat(dStatus(d)).isEqualTo("DELIVERED");
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("NOT_RESENDABLE");
    }

    /** 주소 오류로 다시 보낼 때 받는 곳을 고칠 수 있고, 주문 배송지는 그대로인지 검사한다. */
    @Test
    void 주소_오류로_다시_보낼때_받는_곳을_고칠수있고_주문배송지는_그대로() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        issues.add(d, issue("LOST"), WORKER);
        issues.lost(d, WORKER);
        long orderId = jdbc.queryForObject("SELECT order_id FROM delivery WHERE delivery_id = ?", Long.class, d);
        String beforePostal = jdbc.queryForObject("SELECT postal_code FROM order_address WHERE order_id = ?", String.class, orderId);
        // 주문배송지와 같은 검사: 우편번호가 틀리면 막힘
        assertThat(code(() -> orders.checkedRecipient(new com.shoppingmall.order.service.OrderService.Recipient("새받는분", "01012345678", null, "12", "서울 중구 세종대로 110", null, null))))
                .isNotNull();
        var to = orders.checkedRecipient(new com.shoppingmall.order.service.OrderService.Recipient("새받는분", "01012345678", null, "04524", "서울 중구 세종대로 110", "3층", "경비실"));
        long r = issues.resend(d, CJ, tracking(), to, WORKER);
        var row = jdbc.queryForMap("SELECT recipient_name, postal_code, base_address, detail_address, recipient_phone_number FROM delivery WHERE delivery_id = ?", r);
        assertThat(crypto.decrypt((String) row.get("recipient_name"))).isEqualTo("새받는분");
        assertThat(row.get("postal_code")).isEqualTo("04524");
        assertThat(crypto.decrypt((String) row.get("base_address"))).isEqualTo("서울 중구 세종대로 110");
        assertThat(row.get("recipient_phone_number")).isNull();
        assertThat(jdbc.queryForObject("SELECT postal_code FROM order_address WHERE order_id = ?", String.class, orderId)).isEqualTo(beforePostal);
    }

    /** 주소 오류로 되돌아오면 손님이 왕복 배송비(기준 배송비 × 2)를 낸 뒤에만 다시 보내는지 검사한다(조건 182). */
    @Test
    void 주소오류로_되돌아오면_손님이_왕복_배송비를_낸_뒤에만_다시_보낸다() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        long orderId = jdbc.queryForObject("SELECT order_id FROM delivery WHERE delivery_id = ?", Long.class, d);
        issues.add(d, issue("ADDRESS_ERROR"), WORKER);
        issues.returned(d, null, WORKER);
        // 내기 전에는 다시 못 보냄(조건 182)
        assertThat(code(() -> issues.resend(d, CJ, tracking(), WORKER))).isEqualTo("RESEND_FEE_UNPAID");
        // 청구: 금액 = 기준 배송비 × 2, 기한 = 3일 뒤, 두 번 눌러도 한 줄
        long c = issues.requestResendFee(d, WORKER);
        assertThat(issues.requestResendFee(d, WORKER)).isEqualTo(c);
        int base = jdbc.queryForObject("SELECT base_delivery_fee_amount FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1", Integer.class);
        var row = jdbc.queryForMap("SELECT collection_amount, collection_status_code, collection_due_at FROM payment_collection WHERE payment_collection_id = ?", c);
        assertThat(((Number) row.get("collection_amount")).intValue()).isEqualTo(base * 2);
        assertThat(row.get("collection_status_code")).isEqualTo("PENDING");
        assertThat((LocalDateTime) row.get("collection_due_at")).isAfter(now.plusDays(2)).isBefore(now.plusDays(4));
        // 손님 화면에 보이고, 카드로 냄
        assertThat(body(call(get("/api/orders/" + orderId + "/resend-fee"), null))).contains("\"amount\":" + base * 2);
        String started = body(call(post("/api/orders/" + orderId + "/resend-fee/payment"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isCreated()));
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + JsonPath.read(started, "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(started, "$.amount") + "}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE payment_collection_id = ?", String.class, c)).isEqualTo("PAID");
        assertThat(code(() -> issues.requestResendFee(d, WORKER))).isEqualTo("RESEND_FEE_ALREADY_PAID");
        // 낸 뒤에는 다시 보냄. 다시 보냄을 취소하면 낸 돈을 아직 안 쓴 것이라 또 보낼 수 있음
        long r = issues.resend(d, CJ, tracking(), WORKER);
        delivery.cancel(r, "송장번호를 잘못 적음", WORKER);
        assertThat(issues.resend(d, CJ, tracking(), WORKER)).isPositive();
    }

    /** 파손처럼 손님 탓이 아닌 문제는 왕복 배송비를 받지 않고 바로 다시 보내는지 검사한다. */
    @Test
    void 파손처럼_손님_탓이_아닌_문제는_왕복_배송비를_받지_않는다() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        issues.add(d, issue("DAMAGED"), WORKER);
        issues.returned(d, null, WORKER);
        assertThat(code(() -> issues.requestResendFee(d, WORKER))).isEqualTo("RESEND_FEE_NOT_NEEDED");
        assertThat(issues.resend(d, CJ, tracking(), WORKER)).isPositive();
    }

    /**
     * 왕복 배송비를 기한까지 내지 않으면 관리자가 왕복 배송비를 빼고 환불로 끝내는지 검사한다.
     * 끝낸 뒤에는 다시 보내거나 또 끝내거나 다시 청구할 수 없는지도 본다.
     */
    @Test
    void 왕복_배송비를_기한까지_안_내면_관리자가_왕복_배송비를_빼고_환불로_끝낸다() throws Exception {
        long v = variant(10), it = paidItem(v, 1);
        long d = sent(it, 1);
        long orderId = jdbc.queryForObject("SELECT order_id FROM delivery WHERE delivery_id = ?", Long.class, d);
        issues.add(d, issue("ABSENT"), WORKER);
        issues.returned(d, null, WORKER);
        // 청구하기 전·기한 안에는 못 끝냄
        assertThat(code(() -> issues.finishWithRefund(d, WORKER))).isEqualTo("RESEND_FEE_NOT_EXPIRED");
        long c = issues.requestResendFee(d, WORKER);
        assertThat(code(() -> issues.finishWithRefund(d, WORKER))).isEqualTo("RESEND_FEE_NOT_EXPIRED");
        jdbc.update("UPDATE payment_collection SET created_at = ?, collection_due_at = ? WHERE payment_collection_id = ?", now.minusDays(4), now.minusMinutes(1), c);   // 기한 지남
        assertThat(issues.resendFee(d).get("expired")).isEqualTo(true);
        int paid = jdbc.queryForObject("SELECT p.approved_payment_amount FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER'", Integer.class, orderId);
        int base = jdbc.queryForObject("SELECT base_delivery_fee_amount FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1", Integer.class);
        var r = issues.finishWithRefund(d, WORKER);
        // 주문이 모두 취소되어 낸 돈 전부에서 왕복 배송비만 뺌
        assertThat(r.refundAmount()).isEqualTo(paid - base * 2);
        assertThat(jdbc.queryForObject("SELECT return_delivery_fee_deduction_amount FROM refund WHERE refund_id = ?", Integer.class, r.refundId())).isEqualTo(base * 2);
        assertThat(itemStatus(it)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE payment_collection_id = ?", String.class, c)).isEqualTo("EXPIRED");
        // 끝낸 뒤에는 다시 보내지도, 또 끝내지도 못함
        assertThat(code(() -> issues.finishWithRefund(d, WORKER))).isEqualTo("NOT_REFUNDABLE");
        assertThat(code(() -> issues.requestResendFee(d, WORKER))).isEqualTo("RESEND_FEE_NOT_NEEDED");   // 취소된 송장에 또 청구하지 않음
        assertThat(issues.resendFee(d).get("required")).isEqualTo(false);
    }
}
