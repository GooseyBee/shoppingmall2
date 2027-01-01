package com.shoppingmall.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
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
import com.shoppingmall.order.service.OrderJobs;
import com.shoppingmall.payment.FakeGateway.Mode;
import com.shoppingmall.payment.service.BusinessDays;
import com.shoppingmall.payment.service.PaymentJobs;
import com.shoppingmall.payment.service.PaymentService;

/**
 * 결제 시험(5-4). 대행사는 가짜(FakeGateway)로 바꿔 끼운다(5-4 ★2). 설계 규칙마다 하나씩.
 * @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentFlowTest {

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
    @Autowired OrderJobs orderJobs;
    @Autowired BusinessDays businessDays;
    @Autowired PaymentJobs jobs;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    int seq = 0;

    /** 시험마다 가짜 대행사의 상태와 호출 기록을 처음으로 되돌린다. */
    @BeforeEach
    void setUp() {
        toss.reset();
        com.shoppingmall.common.TestPolicies.pinTo2026(jdbc);   // 돌리는 날에 상관없이 2026년 정책으로
    }

    // ───────── 준비 ─────────

    /** 판매 중인 시험 상품과 가격 이력을 넣고 상품 번호를 돌려준다. */
    long product(int price) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZP" + (++seq) + System.nanoTime() % 100000, "결제시험" + seq, now.minusDays(1));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')",
                id, now.minusDays(1), price);
        return id;
    }

    /** 상품에 단품(검정·M) 하나를 재고 수와 함께 넣고 단품 번호를 돌려준다. */
    long variant(long productId, int stock) {
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) "
                + "VALUES (?, 'BK', 'M', ?, ?)", productId, "ZV" + productId, stock);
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

    /** 시험 회원(user05)으로 로그인한다. */
    void login() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    /** 우편번호를 받아 받는 사람 정보 JSON을 만든다. */
    String recipient(String postal) {
        return "{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"" + postal + "\",\"baseAddress\":\"서울 중구 세종대로 1\"}";
    }

    /** 단품·수량·주문 경로·결제 수단·우편번호로 주문을 만들고 주문 번호를 돌려준다. */
    long order(long variantId, int qty, String source, String method, String postal) throws Exception {
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"" + source
                + "\",\"paymentMethod\":\"" + method + "\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}]"
                + ",\"recipient\":" + recipient(postal) + "}";
        return ((Number) JsonPath.read(body(call(post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    /** 결제하기 → 결제창(가짜) → 승인. 돌려주는 값: [결제요청키, paymentKey] */
    String[] pay(long orderId, String method) throws Exception {
        String started = body(call(post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"" + method + "\"}")
                .andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        String paymentKey = "pk_" + UUID.randomUUID();
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"" + paymentKey + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}")
                .andExpect(status().isOk());
        return new String[] {key, paymentKey};
    }

    /** 결제요청키로 결제 줄 하나를 읽어 온다. */
    Map<String, Object> payment(String requestKey) {
        return jdbc.queryForMap("SELECT * FROM payment WHERE payment_request_key = ?", requestKey);
    }

    /** 주문의 받을 돈(ORDER) 수납 상태를 읽어 온다. */
    String collectionStatus(long orderId) {
        return jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'ORDER'",
                String.class, orderId);
    }

    /** 단품의 예약 수량(주문했지만 아직 출고 안 된 수)을 읽어 온다. */
    int reserved(long variantId) {
        return jdbc.queryForObject("SELECT reserved_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, variantId);
    }

    // ───────── 결제하기·승인(조건 85·87·89·95·108·210·213·215, 주문 조건 10·34) ─────────

    /**
     * 주문하면 받을 돈 1건이 생기고, 카드 승인이 되면 결제완료·수납완료·배송준비중이 되며 장바구니에서 지워지는지 검사한다.
     * 같은 결제를 다시 승인해도 대행사에 두 번 보내지 않는지도 본다.
     */
    @Test
    void 주문하면_받을돈_1건이_생기고_카드승인되면_결제완료_수납완료_배송준비중_장바구니에서_지움() throws Exception {
        login();
        long v = variant(product(20000), 10);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}").andExpect(status().isOk());
        long id = order(v, 1, "CART", "CARD", "04524");
        var c = jdbc.queryForMap("SELECT * FROM payment_collection WHERE order_id = ?", id);
        assertThat(c.get("collection_amount")).isEqualTo(23000);      // 결제예정금액 = 20000 + 배송비 3000
        assertThat(c.get("collection_status_code")).isEqualTo("PENDING");
        assertThat(c.get("collection_due_at")).isNull();

        String[] k = pay(id, "CARD");
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("PAID");
        assertThat(p.get("approved_payment_amount")).isEqualTo(23000);
        assertThat(p.get("provider_payment_key")).isEqualTo(k[1]);
        assertThat(p.get("payment_approved_at")).isNotNull();
        long activeMerchant = jdbc.queryForObject("SELECT payment_provider_merchant_id FROM payment_provider_merchant "
                + "WHERE merchant_start_at <= NOW() AND merchant_end_at IS NULL", Long.class);
        assertThat(p.get("payment_provider_merchant_id")).isEqualTo(activeMerchant);  // 지금 사용 기간 안인 상점(조건 236)
        var card = jdbc.queryForMap("SELECT * FROM payment_card WHERE payment_id = ?", p.get("payment_id"));
        assertThat(card.get("card_type_code")).isEqualTo("CREDIT");
        assertThat((String) card.get("masked_card_number")).contains("*");
        assertThat(collectionStatus(id)).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT CONCAT(h.previous_status_code,'>',h.changed_status_code,':',h.change_actor_code) "
                + "FROM order_item_status_history h JOIN order_item i USING(order_item_id) WHERE i.order_id = ? "
                + "ORDER BY h.status_changed_at DESC LIMIT 1", String.class, id)).isEqualTo("PENDING>PREPARING:SYSTEM");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE product_variant_id = ?", Integer.class, v)).isZero();
        // 대행사 요청 기록: 원문 암호화, 90일 뒤 비움(조건 124·232)
        var log = jdbc.queryForMap("SELECT * FROM payment_provider_request WHERE payment_id = ?", p.get("payment_id"));
        assertThat(log.get("provider_request_type_code")).isEqualTo("APPROVE");
        assertThat(log.get("provider_request_result_code")).isEqualTo("SUCCESS");
        assertThat((String) log.get("provider_response_raw_text")).startsWith("v1:");
        // 이제 주문 목록에 보임(D107)
        call(get("/api/members/me/orders"), null).andExpect(jsonPath("$[*].orderId", hasItem((int) id)))
                .andExpect(jsonPath("$[?(@.orderId == " + id + ")].statusLabel", hasItem("배송준비중")));   // 모두 같은 상태면 이름만(알릴 것 68)
        // 같은 결제를 다시 승인하려 해도 대행사에 두 번 보내지 않음
        int calls = toss.calls.size();
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"" + k[1] + "\",\"orderId\":\"" + k[0] + "\",\"amount\":23000}")
                .andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        assertThat(toss.calls).hasSize(calls);
    }

    /** 바로구매 주문은 결제해도 장바구니를 지우지 않는지 검사한다. */
    @Test
    void 바로구매_주문은_결제해도_장바구니를_지우지_않음() throws Exception {
        login();
        long v = variant(product(20000), 10);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}").andExpect(status().isOk());
        pay(order(v, 1, "DIRECT", "CARD", "04524"), "CARD");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE product_variant_id = ?", Integer.class, v)).isEqualTo(1);
    }

    /** 간편결제는 대행사가 알려 준 간편결제사(카카오페이)로 남고 간편결제 상세 줄이 생기는지 검사한다. */
    @Test
    void 간편결제는_대행사가_알려준_간편결제사로_남고_간편결제_상세를_만듦() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "KAKAOPAY", "04524");
        toss.confirmMode = Mode.EASY_KAKAO;
        var p = payment(pay(id, "KAKAOPAY")[0]);
        assertThat(p.get("payment_method_code")).isEqualTo("KAKAOPAY");
        assertThat(jdbc.queryForObject("SELECT easy_payment_paid_amount FROM payment_easy WHERE payment_id = ?", Integer.class,
                p.get("payment_id"))).isEqualTo(23000);
    }

    /** 돌아온 금액이 다르면 승인하지 않고, 대행사가 다른 금액으로 승인하면 시스템이 바로 전액 취소하는지 검사한다(조건 95). */
    @Test
    void 돌아온_금액이_다르면_승인하지_않고_승인금액이_다르면_바로_취소() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        String started = body(call(post("/api/orders/" + id + "/payments"), "{\"paymentMethod\":\"CARD\"}"));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_x\",\"orderId\":\"" + key + "\",\"amount\":100}")
                .andExpect(jsonPath("$.paymentStatusCode").value("FAILED")).andExpect(jsonPath("$.failureCode").value("AMOUNT_MISMATCH"));
        assertThat(toss.calls).isEmpty();

        // 대행사가 다른 금액으로 승인하면 시스템이 곧바로 전액 취소(조건 95), 주문은 그대로 입금 전
        toss.approveAmountOverride = 1000;
        var p = payment(pay(id, "CARD")[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("CANCELED");
        var cancel = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_id = ?", p.get("payment_id"));
        assertThat(cancel.get("cancel_reason_code")).isEqualTo("AMOUNT_MISMATCH");
        assertThat(cancel.get("cancel_actor_code")).isEqualTo("SYSTEM");
        assertThat(cancel.get("refund_id")).isNull();
        assertThat(cancel.get("cancel_status_code")).isEqualTo("DONE");
        assertThat(collectionStatus(id)).isEqualTo("PENDING");
    }

    /** 카드사가 거절하면 결제가 실패로 남고, 새 결제 줄로 다시 결제할 수 있는지 검사한다. */
    @Test
    void 카드사가_거절하면_실패로_남고_다시_결제할수_있음() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        toss.confirmMode = Mode.ERROR;
        var p = payment(pay(id, "CARD")[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("FAILED");
        assertThat(p.get("payment_failure_code")).isEqualTo("REJECT_CARD_COMPANY");
        assertThat(p.get("payment_failed_at")).isNotNull();
        toss.confirmMode = Mode.CARD;
        assertThat(payment(pay(id, "CARD")[0]).get("payment_status_code")).isEqualTo("PAID");   // 새 결제 줄(조건 94·138)
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc USING(payment_collection_id) "
                + "WHERE pc.order_id = ?", Integer.class, id)).isEqualTo(2);
    }

    /** 승인 응답이 끊기면 다시 승인하지 않고 재조회로 결과를 정하는지 검사한다. */
    @Test
    void 응답이_끊기면_다시_승인하지_않고_재조회로_결과를_정함() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        toss.confirmMode = Mode.NO_RESPONSE;
        var p = payment(pay(id, "CARD")[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("PAID");
        assertThat(jdbc.queryForList("SELECT CONCAT(provider_request_type_code,':',provider_request_result_code) FROM payment_provider_request "
                + "WHERE payment_id = ? ORDER BY payment_provider_request_id", String.class, p.get("payment_id")))
                .containsExactly("APPROVE:NO_RESPONSE", "LOOKUP:SUCCESS");
        assertThat(toss.calls.stream().filter(s -> s.startsWith("confirm")).count()).isEqualTo(1);
    }

    /** 이미 결제했거나 결제 기한이 지난 주문은 결제하기를 막는지 검사한다. */
    @Test
    void 기한이_지났거나_진행중인_결제가_있으면_결제하기를_막음() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        pay(id, "CARD");
        call(post("/api/orders/" + id + "/payments"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isConflict());
        long id2 = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        jdbc.update("UPDATE orders SET ordered_at = ordered_at - INTERVAL 2 HOUR, payment_expires_at = ordered_at + INTERVAL 1 MINUTE WHERE order_id = ?", id2);
        call(post("/api/orders/" + id2 + "/payments"), "{\"paymentMethod\":\"CARD\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_EXPIRED"));
    }

    // ───────── 가상계좌(조건 99·100·106·121·123, 주문 조건 38) ─────────

    /**
     * 가상계좌를 발급하면 입금기한이 결제기한이 되고, 입금 통지가 오면 재조회해서 입금완료가 되는지 검사한다.
     * 같은 통지가 또 오면 줄을 늘리지 않고 받은 횟수만 올리는지도 본다(조건 121).
     */
    @Test
    void 가상계좌를_발급하면_입금기한으로_결제기한이_바뀌고_통지가_오면_재조회해서_입금완료() throws Exception {
        login();
        long v = variant(product(20000), 10);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}").andExpect(status().isOk());
        long id = order(v, 1, "CART", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        String[] k = pay(id, "VIRTUAL_ACCOUNT");
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("WAITING_DEPOSIT");
        var va = jdbc.queryForMap("SELECT * FROM payment_virtual_account WHERE payment_id = ?", p.get("payment_id"));
        assertThat((String) va.get("virtual_account_number")).startsWith("v1:");
        LocalDateTime due = (LocalDateTime) va.get("deposit_expires_at");
        // 대행사가 준 입금기한을 그대로(가짜 대행사는 정책 1440분보다 47초 짧게 줌)
        LocalDateTime tossDue = PaymentService.time((String) ((Map<?, ?>) toss.payments.get(k[1]).get("virtualAccount")).get("dueDate"), null);
        assertThat(due).isEqualTo(tossDue);
        assertThat(jdbc.queryForObject("SELECT payment_expires_at FROM orders WHERE order_id = ?", LocalDateTime.class, id)).isEqualTo(due);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE product_variant_id = ?", Integer.class, v)).isZero();  // 발급 때 지움
        call(get("/api/members/me/orders/" + id), null).andExpect(jsonPath("$.payment.virtualAccountNumber").value("X1234567890123"));
        call(get("/api/members/me/orders"), null).andExpect(jsonPath("$[*].orderId", hasItem((int) id)));

        // 입금 → 통지(본문은 믿지 않고 재조회)
        toss.deposit(k[1]);
        String raw = "{\"createdAt\":\"2026-12-13T10:00:00.000000\",\"secret\":\"s\",\"status\":\"DONE\",\"transactionKey\":\"t\",\"orderId\":\"" + k[0] + "\"}";
        call(post("/api/payments/toss/webhook"), raw).andExpect(jsonPath("$.result").value("DONE"));
        p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("PAID");
        assertThat((String) jdbc.queryForObject("SELECT depositor_name FROM payment_virtual_account WHERE payment_id = ?", String.class,
                p.get("payment_id"))).startsWith("v1:");
        assertThat(collectionStatus(id)).isEqualTo("PAID");
        var noti = jdbc.queryForMap("SELECT * FROM payment_provider_notification WHERE payment_id = ?", p.get("payment_id"));
        assertThat(noti.get("notification_type_code")).isEqualTo("DEPOSIT");
        assertThat(noti.get("notification_status_code")).isEqualTo("DONE");
        // 같은 통지가 또 오면 줄을 늘리지 않고 횟수만(조건 121)
        call(post("/api/payments/toss/webhook"), raw).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT notification_received_count FROM payment_provider_notification WHERE payment_id = ?",
                Integer.class, p.get("payment_id"))).isEqualTo(2);
    }

    /** 맞는 결제가 없는 통지도 버리지 않고 UNMATCHED로 남기는지 검사한다. */
    @Test
    void 맞는_결제가_없는_통지도_남김() throws Exception {
        call(post("/api/payments/toss/webhook"), "{\"eventType\":\"PAYMENT_STATUS_CHANGED\",\"data\":{\"orderId\":\"nope\"}}")
                .andExpect(jsonPath("$.result").value("UNMATCHED"));
    }

    /** 가상계좌 입금기한이 지나면 주문이 취소되고 결제·수납이 기한만료가 되며, 그 뒤 들어온 돈은 늦은 입금 환불이 되는지 검사한다. */
    @Test
    void 입금기한이_지나면_주문이_취소되고_결제와_수납은_기한만료() throws Exception {
        login();
        long v = variant(product(20000), 10);
        long id = order(v, 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        String[] k = pay(id, "VIRTUAL_ACCOUNT");
        jdbc.update("UPDATE orders SET ordered_at = ordered_at - INTERVAL 2 HOUR, payment_expires_at = ordered_at + INTERVAL 1 MINUTE WHERE order_id = ?", id);
        orderJobs.cancelExpiredOrders();
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("EXPIRED");
        assertThat(p.get("payment_expired_at")).isNotNull();
        assertThat(collectionStatus(id)).isEqualTo("EXPIRED");
        assertThat(reserved(v)).isZero();
        // 기한이 지난 뒤 들어온 돈도 늦은 입금(조건 272)
        toss.deposit(k[1]);
        webhookDone(k[0]);
        assertThat(jdbc.queryForObject("SELECT refund_reason_code FROM refund WHERE order_id = ? AND refund_status_code = 'REQUESTED'",
                String.class, id)).isEqualTo("LATE_PAYMENT");
    }

    /**
     * 입금 전에 고객이 취소하면 입금전취소·수납취소가 되고 결제취소 줄은 없는지 검사한다.
     * 그 뒤 돈이 들어오면 늦은 입금 환불을 만들고, 계좌를 받아 환불 완료까지 가는지도 본다(조건 272, D287·D288).
     */
    @Test
    void 입금전에_고객이_취소하면_입금전취소_수납취소_결제취소줄은_없음() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        var k = pay(id, "VIRTUAL_ACCOUNT");
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("VOIDED");
        assertThat(collectionStatus(id)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT collection_canceled_at FROM payment_collection WHERE order_id = ?", LocalDateTime.class, id)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_cancel WHERE payment_id = ?", Integer.class, p.get("payment_id"))).isZero();
        // 대행사에는 계좌 정보 없이 전체 취소(VOID)를 보내 가상계좌를 닫음(조건 99, D288)
        assertThat(toss.calls).contains("cancel " + k[1] + " null");
        assertThat(toss.lastRefundAccount).isNull();
        var req = jdbc.queryForMap("SELECT * FROM payment_provider_request WHERE payment_id = ? AND provider_request_type_code = 'VOID'", p.get("payment_id"));
        assertThat(req.get("payment_cancel_id")).isNull();
        assertThat(req.get("provider_request_result_code")).isEqualTo("SUCCESS");

        // 그래도 돈이 들어오면 늦은 입금: 환불을 요청 상태로 만들고 손님에게 계좌를 받음(조건 272, D288 ★1)
        toss.deposit(k[1]);
        webhookDone(k[0]);
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("PAID");
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(rf.get("refund_reason_code")).isEqualTo("LATE_PAYMENT");
        assertThat(rf.get("refund_status_code")).isEqualTo("REQUESTED");
        assertThat(rf).containsEntry("refund_item_total_amount", 20000).containsEntry("delivery_fee_refund_amount", 3000).containsEntry("refund_amount", 23000);
        assertThat(rf.get("refund_bank_code")).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refund_item WHERE refund_id = ?", Integer.class, rf.get("refund_id"))).isEqualTo(1);
        long refundId = ((Number) rf.get("refund_id")).longValue();
        call(get("/api/orders/" + id + "/refunds"), null).andExpect(jsonPath("$[0].accountNeeded").value(true));

        call(post("/api/orders/" + id + "/refunds/" + refundId + "/account"), "{\"bankCode\":\"88\",\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refundStatusCode").value("IN_PROGRESS")).andExpect(jsonPath("$.accountNeeded").value(false));
        assertThat(toss.lastRefundAccount.accountNumber()).isEqualTo("110123456789");
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE refund_id = ?", refundId);
        assertThat(c).containsEntry("cancel_amount", 23000).containsEntry("cancel_reason_code", "LATE_PAYMENT").containsEntry("cancel_status_code", "DONE");
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat((String) jdbc.queryForObject("SELECT refund_account_number FROM refund WHERE refund_id = ?", String.class, refundId)).startsWith("v1:");
        // 대행사 환불이 끝나면 환불 완료(D287)
        toss.payments.get(k[1]).put("virtualAccount", new java.util.LinkedHashMap<>(Map.of("refundStatus", "COMPLETED")));
        jobs.syncVirtualAccountRefunds();
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE refund_id = ?", String.class, refundId)).isEqualTo("DONE");
        call(post("/api/orders/" + id + "/refunds/" + refundId + "/account"), "{\"bankCode\":\"88\",\"accountNumber\":\"1\",\"holderName\":\"홍\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_NEEDED"));
    }

    /** 가상계좌 입금 완료(DONE) 통지를 보낸다. */
    void webhookDone(String requestKey) throws Exception {
        String raw = "{\"createdAt\":\"2026-12-13T10:00:00.000000\",\"secret\":\"s\",\"status\":\"DONE\",\"transactionKey\":\"t\",\"orderId\":\"" + requestKey + "\"}";
        call(post("/api/payments/toss/webhook"), raw).andExpect(status().isOk());
    }

    /** 가상계좌 닫기(VOID)가 실패해도 입금전취소는 그대로이고, 미응답 정리 작업이 다시 보내지 않는지 검사한다. */
    @Test
    void 가상계좌_닫기가_실패해도_입금전취소는_그대로고_다시_보내지_않음() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.voidFails = true;
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("VOIDED");
        assertThat(jdbc.queryForObject("SELECT provider_request_result_code FROM payment_provider_request WHERE payment_id = ? "
                + "AND provider_request_type_code = 'VOID'", String.class, p.get("payment_id"))).isEqualTo("FAILED");
        jobs.resolveUnanswered();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_provider_request WHERE payment_id = ? AND provider_request_type_code = 'VOID'",
                Integer.class, p.get("payment_id"))).isEqualTo(1);
    }

    // ───────── 결제 뒤 취소·환불(주문 조건 35·37·58·59, 결제 조건 113~117·143·146~153) ─────────

    /**
     * 결제 뒤 일부 수량만 취소하면 주문 줄을 나누고, 무료배송이 깨지면 처음 배송비를 빼고 돌려주는지 검사한다.
     * 남은 것을 모두 취소하면 뺐던 배송비까지 모두 돌려주는지도 본다.
     */
    @Test
    void 결제뒤_일부수량_취소는_줄을_나누고_무료배송이_깨지면_처음배송비를_빼고_돌려줌() throws Exception {
        login();
        long v = variant(product(30000), 10);
        long id = order(v, 2, "DIRECT", "CARD", "04524");     // 60000, 무료 배송
        var k = pay(id, "CARD");
        long line = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, id);

        String res = body(call(post("/api/orders/" + id + "/cancel"),
                "{\"reasonCode\":\"CHANGE_OF_MIND\",\"items\":[{\"orderItemId\":" + line + ",\"quantity\":1}]}").andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(res, "$.refund.refundItemTotalAmount")).isEqualTo(30000);
        assertThat((Integer) JsonPath.read(res, "$.refund.initialDeliveryFeeDeductionAmount")).isEqualTo(3000);   // 남은 30000 < 50000
        assertThat((Integer) JsonPath.read(res, "$.refund.refundAmount")).isEqualTo(27000);
        assertThat((String) JsonPath.read(res, "$.refund.refundStatusCode")).isEqualTo("DONE");

        // 줄 나누기: 원래 줄 1개 남고, 새 줄 1개 취소(원주문상품 = 원래 줄)
        var orig = jdbc.queryForMap("SELECT * FROM order_item WHERE order_item_id = ?", line);
        assertThat(orig.get("order_quantity")).isEqualTo(1);
        assertThat(orig.get("order_item_payment_amount")).isEqualTo(30000);
        assertThat(orig.get("order_item_status_code")).isEqualTo("PREPARING");
        var split = jdbc.queryForMap("SELECT * FROM order_item WHERE origin_order_item_id = ?", line);
        assertThat(split.get("order_quantity")).isEqualTo(1);
        assertThat(split.get("order_item_status_code")).isEqualTo("CANCELED");
        assertThat(reserved(v)).isEqualTo(1);
        var p = payment(k[0]);
        assertThat(p.get("payment_status_code")).isEqualTo("PARTIAL_CANCELED");
        assertThat(p.get("canceled_total_amount")).isEqualTo(27000);
        var cancel = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_id = ?", p.get("payment_id"));
        assertThat(cancel.get("cancel_status_code")).isEqualTo("DONE");
        assertThat(cancel.get("remaining_amount")).isEqualTo(33000);
        assertThat(cancel.get("cancel_actor_code")).isEqualTo("CUSTOMER");
        assertThat(toss.lastCancelReason).isEqualTo("고객취소");       // 사유내용이 없으면 코드 이름(조건 143)
        var refund = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(refund.get("refund_due_at")).isEqualTo(businessDays.plus((LocalDateTime) refund.get("refund_requested_at"), 3));
        assertThat(jdbc.queryForObject("SELECT refund_item_amount FROM refund_item WHERE refund_id = ?", Integer.class, refund.get("refund_id")))
                .isEqualTo(30000);

        // 남은 것 모두 취소: 낸 배송비(앞에서 뺀 처음 배송비)까지 남은 금액을 모두 돌려줌
        res = body(call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(res, "$.refund.refundAmount")).isEqualTo(33000);
        assertThat((Integer) JsonPath.read(res, "$.refund.deliveryFeeRefundAmount")).isEqualTo(3000);
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(reserved(v)).isZero();
    }

    /** 이미 나눈 줄은 다시 나누지 않고(NOT_SPLITTABLE), 출고된 상품은 취소할 수 없는지(NOT_CANCELABLE) 검사한다. */
    @Test
    void 나눈_줄은_다시_나누지_않고_출고된_상품은_취소할수_없음() throws Exception {
        login();
        long id = order(variant(product(10000), 10), 3, "DIRECT", "CARD", "04524");
        pay(id, "CARD");
        long line = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, id);
        jdbc.update("UPDATE order_item SET origin_order_item_id = order_item_id WHERE order_item_id = ?", line);   // 나눈 줄처럼
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"items\":[{\"orderItemId\":" + line + ",\"quantity\":1}]}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_SPLITTABLE"));
        jdbc.update("UPDATE order_item SET order_item_status_code = 'SHIPPING' WHERE order_item_id = ?", line);
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_CANCELABLE"));
    }

    /**
     * 가상계좌로 낸 주문을 취소하면 환불계좌가 꼭 필요하고, 계좌번호를 암호화해 남기는지 검사한다.
     * 대행사 환불이 처리 중이면 환불을 완료로 하지 않다가, 완료되면 완료로 바꾸는지도 본다(조건 271, D287).
     */
    @Test
    void 가상계좌로_낸_주문을_취소하면_환불계좌가_필요하고_암호화해_남김() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.deposit(k[1]);
        call(post("/api/orders/" + id + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));

        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"ETC\",\"reasonContent\":\"사이즈를 잘못 골랐어요\","
                + "\"refundAccount\":{\"bankCode\":\"88\",\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refund.refundAmount").value(23000));
        var refund = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(refund.get("refund_bank_code")).isEqualTo("88");
        assertThat((String) refund.get("refund_account_number")).startsWith("v1:");
        assertThat(toss.lastRefundAccount.accountNumber()).isEqualTo("110123456789");
        assertThat(toss.lastCancelReason).isEqualTo("사이즈를 잘못 골랐어요");
        assertThat(jdbc.queryForObject("SELECT virtual_account_refund_status_code FROM payment_cancel c JOIN payment p USING(payment_id) "
                + "WHERE p.payment_request_key = ?", String.class, k[0])).isEqualTo("PENDING");
        // 처리중이면 환불을 완료로 하지 않음(결제 조건 271, D287)
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE order_id = ?", String.class, id)).isEqualTo("IN_PROGRESS");

        jobs.syncVirtualAccountRefunds();   // 대행사도 아직 처리중: 그대로
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE order_id = ?", String.class, id)).isEqualTo("IN_PROGRESS");
        vaRefundStatus(k[1], "COMPLETED");
        jobs.syncVirtualAccountRefunds();
        var done = jdbc.queryForMap("SELECT refund_status_code, refund_completed_at FROM refund WHERE order_id = ?", id);
        assertThat(done.get("refund_status_code")).isEqualTo("DONE");
        assertThat(done.get("refund_completed_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT virtual_account_refund_status_code FROM payment_cancel c JOIN payment p USING(payment_id) "
                + "WHERE p.payment_request_key = ?", String.class, k[0])).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForList("SELECT provider_request_type_code FROM payment_provider_request r JOIN payment p USING(payment_id) "
                + "WHERE p.payment_request_key = ? ORDER BY payment_provider_request_id", String.class, k[0])).endsWith("CANCEL", "LOOKUP", "LOOKUP");
    }

    /** 가상계좌 환불을 재조회했더니 실패면 환불도 실패가 되고, 그 뒤로는 다시 묻지 않는지 검사한다. */
    @Test
    void 가상계좌_환불이_재조회에서_실패면_환불도_실패() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.deposit(k[1]);
        call(post("/api/orders/" + id + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\","
                + "\"refundAccount\":{\"bankCode\":\"88\",\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}")
                .andExpect(status().isOk());
        vaRefundStatus(k[1], "PARTIAL_FAILED");
        jobs.syncVirtualAccountRefunds();
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE order_id = ?", String.class, id)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT virtual_account_refund_status_code FROM payment_cancel c JOIN payment p USING(payment_id) "
                + "WHERE p.payment_request_key = ?", String.class, k[0])).isEqualTo("PARTIAL_FAILED");
        int before = toss.calls.size();
        jobs.syncVirtualAccountRefunds();   // 처리중이 아니므로 다시 묻지 않음
        assertThat(toss.calls.subList(before, toss.calls.size())).noneMatch(c -> c.equals("lookup " + k[1]));
    }

    /** 가짜 대행사에 있는 결제의 가상계좌 환불 상태를 시험용 값으로 바꾼다. */
    @SuppressWarnings("unchecked")
    private void vaRefundStatus(String paymentKey, String status) {
        ((Map<String, Object>) toss.payments.get(paymentKey).get("virtualAccount")).put("refundStatus", status);
    }

    /** 취소 응답이 끊기면 재조회로 취소 완료를 확인하는지 검사한다. */
    @Test
    void 취소_응답이_끊기면_재조회로_완료를_확인함() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        var k = pay(id, "CARD");
        toss.cancelNoResponse = true;
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(jdbc.queryForList("SELECT CONCAT(provider_request_type_code,':',provider_request_result_code) FROM payment_provider_request r "
                + "JOIN payment p USING(payment_id) WHERE p.payment_request_key = ? ORDER BY payment_provider_request_id", String.class, k[0]))
                .containsExactly("APPROVE:SUCCESS", "CANCEL:NO_RESPONSE", "LOOKUP:SUCCESS");
    }

    /**
     * 대행사에 없는 결제를 다시 묻는 일은 실패로 끝내고 되풀이하지 않는지 검사한다.
     * 승인중으로 남은 결제도 대행사가 모르면 실패(NOT_FOUND_PAYMENT)가 되는지 본다.
     */
    @Test
    void 대행사에_없는_결제를_다시_묻는_일은_실패로_끝내고_되풀이하지_않음() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        String[] k = pay(id, "CARD");
        long payId = ((Number) payment(k[0]).get("payment_id")).longValue();
        // 결제취소가 요청 상태로 남았는데 대행사가 그 결제를 모른다(예시 데이터의 가짜 결제키와 같은 경우)
        jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, refund_amount, refund_due_at) "
                + "VALUES (?, 'ETC', 1000, 1000, NOW())", id);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO payment_cancel (payment_id, refund_id, cancel_request_key, cancel_amount, cancel_status_code, cancel_reason_code, "
                + "cancel_reason_content, cancel_actor_code, cancel_requested_at, cancel_attempt_count, updated_at) VALUES (?, ?, ?, 1000, 'REQUESTED', 'ETC', '시험', 'CUSTOMER', "
                + "NOW() - INTERVAL 5 MINUTE, 1, NOW() - INTERVAL 5 MINUTE)", payId, refundId, "nf-" + UUID.randomUUID());
        long cancelId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        toss.payments.remove(k[1]);
        jobs.resolveUnanswered();
        assertThat(jdbc.queryForObject("SELECT cancel_status_code FROM payment_cancel WHERE payment_cancel_id = ?", String.class, cancelId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE refund_id = ?", String.class, refundId)).isEqualTo("FAILED");
        String lookups = "SELECT COUNT(*) FROM payment_provider_request WHERE payment_id = ? AND provider_request_type_code = 'LOOKUP'";
        assertThat(jdbc.queryForObject(lookups, Integer.class, payId)).isEqualTo(1);
        jobs.resolveUnanswered();   // 다음 1분: 다시 묻지 않음
        assertThat(jdbc.queryForObject(lookups, Integer.class, payId)).isEqualTo(1);

        // 승인중으로 남은 결제도 같음: 결제하기만 하고, 승인 요청이 대행사에 닿지 않은 채 승인중으로 남은 경우
        long id2 = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        String started = body(call(post("/api/orders/" + id2 + "/payments"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isCreated()));
        String key2 = JsonPath.read(started, "$.paymentRequestKey");
        jdbc.update("UPDATE payment SET payment_status_code = 'IN_PROGRESS', provider_payment_key = ?, updated_at = NOW() - INTERVAL 5 MINUTE "
                + "WHERE payment_request_key = ?", "pk_unknown_" + UUID.randomUUID(), key2);
        jobs.resolveUnanswered();
        var p = payment(key2);
        assertThat(p.get("payment_status_code")).isEqualTo("FAILED");
        assertThat(p.get("payment_failure_code")).isEqualTo("NOT_FOUND_PAYMENT");
    }

    /** 취소 응답에서 바로 가상계좌 환불이 실패면 환불도 실패, 완료면 환불도 완료가 되는지 검사한다. */
    @Test
    void 취소_응답에서_바로_가상계좌_환불이_실패면_환불도_실패_완료면_완료() throws Exception {
        login();
        String body = "{\"reasonCode\":\"CHANGE_OF_MIND\",\"refundAccount\":{\"bankCode\":\"88\",\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}";
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.deposit(k[1]);
        call(post("/api/orders/" + id + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        toss.vaRefundStatus = "FAILED";
        call(post("/api/orders/" + id + "/cancel"), body).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE order_id = ?", String.class, id)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT c.virtual_account_refund_status_code FROM payment_cancel c JOIN payment p USING(payment_id) "
                + "WHERE p.payment_request_key = ?", String.class, k[0])).isEqualTo("FAILED");

        long id2 = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        var k2 = pay(id2, "VIRTUAL_ACCOUNT");
        toss.deposit(k2[1]);
        call(post("/api/orders/" + id2 + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        toss.vaRefundStatus = "COMPLETED";
        call(post("/api/orders/" + id2 + "/cancel"), body).andExpect(status().isOk());
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id2);
        assertThat(rf.get("refund_status_code")).isEqualTo("DONE");
        assertThat(rf.get("refund_completed_at")).isNotNull();
    }

    // ───────── 배송지 변경(주문 조건 36, 결제 조건 213) ─────────

    /**
     * 결제 전에 배송지를 바꾸면 추가배송비와 받을 돈을 다시 계산하는지 검사한다.
     * 결제 뒤에는 같은 추가배송비면 바로 바꾸고, 출고 뒤에는 막는지도 본다.
     */
    @Test
    void 배송지를_바꾸면_결제전에는_추가배송비와_받을돈을_다시_계산함() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        call(patch("/api/orders/" + id + "/address"), recipient("63100")).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraDeliveryFeeAmount").value(3000)).andExpect(jsonPath("$.expectedPaymentAmount").value(26000))
                .andExpect(jsonPath("$.address.postalCode").value("63100"));
        assertThat(jdbc.queryForObject("SELECT collection_amount FROM payment_collection WHERE order_id = ?", Integer.class, id)).isEqualTo(26000);
        pay(id, "CARD");
        call(patch("/api/orders/" + id + "/address"), recipient("63101")).andExpect(status().isOk());   // 같은 추가배송비면 바로 바꿈
        jdbc.update("UPDATE order_item SET order_item_status_code = 'SHIPPING' WHERE order_id = ?", id);
        call(patch("/api/orders/" + id + "/address"), recipient("63101"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADDRESS_NOT_CHANGEABLE"));
    }

    /** 주문 배송지의 우편번호를 읽어 온다. */
    String postal(long orderId) {
        return jdbc.queryForObject("SELECT postal_code FROM order_address WHERE order_id = ?", String.class, orderId);
    }

    /** 새 배송지 JSON에 결제 수단을 더한 요청 본문을 만든다. */
    String addressPayment(long orderId, String postal, String method) {
        return recipient(postal).replace("}", ",\"paymentMethod\":\"" + method + "\"}");
    }

    /** 추가배송비 결제 시작 → 승인. 돌려주는 값: 결제요청키 */
    String payExtra(long orderId, String postal) throws Exception {
        String started = body(call(post("/api/orders/" + orderId + "/address/payment"), addressPayment(orderId, postal, "CARD"))
                .andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}")
                .andExpect(status().isOk());
        return key;
    }

    /** 결제 뒤 추가배송비가 늘면 그 자리에서 내고 결제가 끝나야 주소가 바뀌며, 줄면 차액을 돌려주는지 검사한다(조건 218, D289). */
    @Test
    void 결제뒤_추가배송비가_늘면_그자리에서_내고_완료되면_주소가_바뀌고_줄면_차액을_돌려줌() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        var k = pay(id, "CARD");
        call(patch("/api/orders/" + id + "/address"), recipient("63100"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXTRA_PAYMENT_REQUIRED"));
        assertThat(postal(id)).isEqualTo("04524");
        call(post("/api/orders/" + id + "/address/payment"), addressPayment(id, "63100", "VIRTUAL_ACCOUNT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PAYMENT_METHOD"));

        String key = payExtra(id, "63100");
        var c = jdbc.queryForMap("SELECT pc.* FROM payment_collection pc JOIN payment p USING(payment_collection_id) WHERE p.payment_request_key = ?", key);
        assertThat(c).containsEntry("collection_reason_code", "EXTRA_DELIVERY").containsEntry("collection_amount", 3000)
                .containsEntry("collection_status_code", "PAID");
        assertThat(c.get("collection_due_at")).isNotNull();
        assertThat(payment(key).get("payment_status_code")).isEqualTo("PAID");
        assertThat(postal(id)).isEqualTo("63100");
        call(patch("/api/orders/" + id + "/address"), recipient("63101")).andExpect(status().isOk());   // 이미 낸 추가배송비와 같음

        // 줄면 차액을 배송비 환불 + 결제취소(조건 218, D289 ★4)
        call(patch("/api/orders/" + id + "/address"), recipient("04524")).andExpect(status().isOk())
                .andExpect(jsonPath("$.address.postalCode").value("04524"));
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(rf).containsEntry("refund_reason_code", "CUSTOMER").containsEntry("refund_item_total_amount", 0)
                .containsEntry("delivery_fee_refund_amount", 3000).containsEntry("refund_amount", 3000).containsEntry("refund_status_code", "DONE");
        assertThat(jdbc.queryForObject("SELECT cancel_amount FROM payment_cancel WHERE refund_id = ?", Integer.class, rf.get("refund_id"))).isEqualTo(3000);
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("PARTIAL_CANCELED");
        // 다시 늘면 또 내야 함
        call(patch("/api/orders/" + id + "/address"), recipient("63100"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXTRA_PAYMENT_REQUIRED"));
    }

    /** 추가배송비를 낸 주문을 모두 취소하면 추가배송비도 돌려주고, 총 결제액에 추가 수납이 들어가는지 검사한다(조건 218). */
    @Test
    void 추가배송비를_낸_주문을_모두_취소하면_추가배송비도_돌려주고_총결제액에_추가수납이_들어감() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        var k = pay(id, "CARD");
        int expected = jdbc.queryForObject("SELECT expected_payment_amount FROM orders WHERE order_id = ?", Integer.class, id);
        String key = payExtra(id, "63100");
        // 총 결제액 = 결제예정금액 + 완료된 추가 수납(조건 218)
        call(get("/api/members/me/orders/" + id), null).andExpect(jsonPath("$.totalPaymentAmount").value(expected + 3000))
                .andExpect(jsonPath("$.expectedPaymentAmount").value(expected));
        call(get("/api/members/me/orders"), null).andExpect(jsonPath("$[?(@.orderId == " + id + ")].totalPaymentAmount").value(expected + 3000));

        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(rf).containsEntry("refund_amount", expected + 3000).containsEntry("refund_item_total_amount", 20000)
                .containsEntry("delivery_fee_refund_amount", expected + 3000 - 20000).containsEntry("refund_status_code", "DONE");
        assertThat(jdbc.queryForList("SELECT cancel_amount FROM payment_cancel WHERE refund_id = ? ORDER BY payment_cancel_id", Integer.class,
                rf.get("refund_id"))).containsExactly(expected, 3000);
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(payment(key).get("payment_status_code")).isEqualTo("CANCELED");
    }

    /** 가상계좌 환불이 바로 실패하면, 같은 환불의 카드 취소가 끝나도 환불은 실패로 남는지 검사한다. */
    @Test
    void 가상계좌_환불이_바로_실패하면_같은환불의_카드취소가_끝나도_환불은_실패로_남음() throws Exception {
        login();
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        long id = order(variant(product(20000), 10), 1, "DIRECT", "VIRTUAL_ACCOUNT", "04524");
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.deposit(k[1]);
        call(post("/api/orders/" + id + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        toss.confirmMode = Mode.CARD;
        String key = payExtra(id, "63100");
        toss.vaRefundStatus = "FAILED";
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"refundAccount\":{\"bankCode\":\"88\","
                + "\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}").andExpect(status().isOk());
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(jdbc.queryForList("SELECT cancel_status_code FROM payment_cancel WHERE refund_id = ?", String.class, rf.get("refund_id")))
                .containsExactly("DONE", "DONE");
        assertThat(payment(key).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(rf.get("refund_status_code")).isEqualTo("FAILED");   // 카드 취소가 끝나도 완료로 덮이지 않음
        assertThat(rf.get("refund_completed_at")).isNull();
    }

    /** 추가배송비를 내지 않고 기한이 지나면 주소는 그대로이고 수납은 기한만료가 되는지 검사한다. */
    @Test
    void 추가배송비를_안내고_기한이_지나면_주소는_그대로고_수납은_기한만료() throws Exception {
        login();
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        pay(id, "CARD");
        String started = body(call(post("/api/orders/" + id + "/address/payment"), addressPayment(id, "63100", "CARD")).andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        jdbc.update("UPDATE payment_collection SET created_at = NOW() - INTERVAL 2 HOUR, collection_due_at = NOW() - INTERVAL 1 SECOND WHERE order_id = ? AND collection_reason_code = 'EXTRA_DELIVERY'", id);
        jobs.expireExtraCollections();
        assertThat(jdbc.queryForObject("SELECT collection_status_code FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'EXTRA_DELIVERY'",
                String.class, id)).isEqualTo("EXPIRED");
        assertThat(payment(key).get("payment_status_code")).isEqualTo("EXPIRED");
        assertThat(postal(id)).isEqualTo("04524");
    }

    /** 추가배송비가 결제됐는데 새 주소를 모르거나 그사이 출고가 시작되면 그 결제를 취소하는지 검사한다(D289). */
    @Test
    void 추가배송비가_결제됐는데_새주소를_모르거나_그사이_출고되면_그결제를_취소함() throws Exception {
        login();
        // 새 주소를 모름(응답이 끊겨 나중에 완료된 경우와 같음, D289 ★2)
        long id = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        pay(id, "CARD");
        String started = body(call(post("/api/orders/" + id + "/address/payment"), addressPayment(id, "63100", "CARD")).andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        session.removeAttribute("pendingAddress");
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + key + "\",\"amount\":3000}")
                .andExpect(status().isOk());
        assertThat(payment(key).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(postal(id)).isEqualTo("04524");

        // 결제하는 사이 출고가 시작됨(D289 ★3)
        long id2 = order(variant(product(20000), 10), 1, "DIRECT", "CARD", "04524");
        pay(id2, "CARD");
        String started2 = body(call(post("/api/orders/" + id2 + "/address/payment"), addressPayment(id2, "63100", "CARD")).andExpect(status().isCreated()));
        String key2 = JsonPath.read(started2, "$.paymentRequestKey");
        jdbc.update("UPDATE order_item SET order_item_status_code = 'SHIPPING' WHERE order_id = ?", id2);
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + key2 + "\",\"amount\":3000}")
                .andExpect(status().isOk());
        assertThat(payment(key2).get("payment_status_code")).isEqualTo("CANCELED");
        assertThat(postal(id2)).isEqualTo("04524");
    }

    /** 다른 사람의 주문은 결제할 수 없는지(404) 검사한다. */
    @Test
    void 다른사람_주문은_결제할수_없음() throws Exception {
        long id = jdbc.queryForObject("SELECT order_id FROM orders WHERE member_id IS NOT NULL AND member_id <> 5 LIMIT 1", Long.class);
        login();
        call(post("/api/orders/" + id + "/payments"), "{\"paymentMethod\":\"CARD\"}").andExpect(status().isNotFound());
    }
}
