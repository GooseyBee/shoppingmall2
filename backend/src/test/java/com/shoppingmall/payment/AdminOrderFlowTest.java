package com.shoppingmall.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;
import com.shoppingmall.payment.FakeGateway.Mode;

/**
 * 관리자 주문 관리 시험(5-11). 손님이 주문·결제하고 관리자가 찾고·보고·취소하고·메모를 남긴다. 대행사는 가짜.
 * @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminOrderFlowTest {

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
    @Autowired PasswordEncoder encoder;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession customer = new MockHttpSession();
    MockHttpSession admin;
    long adminId;
    int seq;

    /** 시험마다 가짜 대행사의 상태와 호출 기록을 처음으로 되돌린다. */
    @BeforeEach
    void setUp() {
        toss.reset();
        com.shoppingmall.common.TestPolicies.pinTo2026(jdbc);   // 돌리는 날에 상관없이 2026년 정책으로
    }

    /** 주어진 세션(손님 또는 관리자)으로 요청을 보낸다. json이 있으면 본문으로 붙인다. */
    ResultActions as(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    /** 관리자 세션으로 요청을 보내고, 세션이 새로 바뀌었으면 그것으로 갈아 끼운다. */
    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        var r = as(admin, b, json);
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 응답 본문을 글자로 꺼낸다. */
    static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    /** role: 1 전체 관리, 2 상품, 3 상담(주문) */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '주문시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        adminId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        admin = new MockHttpSession();
        adm(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(body(adm(get("/api/admin/auth/two-factor/setup"), null)), "$.secret");
        adm(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 가격·재고를 받아 시험 상품·가격 이력·단품을 넣고 단품 번호를 돌려준다. */
    long variant(int price, int stock) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZO" + (++seq) + System.nanoTime() % 100000, "주문관리시험" + seq, now.minusDays(1));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')",
                id, now.minusDays(1), price);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, ?)",
                id, "ZOV" + id, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 손님(user05)으로 로그인해 바로구매 주문을 만들고 주문 번호를 돌려준다. */
    long order(long variantId, int qty, String method) throws Exception {
        as(customer, post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"" + method
                + "\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\","
                + "\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}";
        return ((Number) JsonPath.read(body(as(customer, post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    /** 손님이 결제하기 → 가짜 결제창 → 승인까지 하고 [결제요청키, paymentKey]를 돌려준다. */
    String[] pay(long orderId, String method) throws Exception {
        String started = body(as(customer, post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"" + method + "\"}").andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        String pk = "pk_" + UUID.randomUUID();
        as(customer, post("/api/payments/confirm"), "{\"paymentKey\":\"" + pk + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}").andExpect(status().isOk());
        return new String[] {key, pk};
    }

    /** 주문의 첫 주문상품 번호를 돌려준다. */
    long itemOf(long orderId) {
        return jdbc.queryForObject("SELECT MIN(order_item_id) FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    /** 주문상품의 가장 최근 상태 이력 한 줄을 읽어 온다. */
    Map<String, Object> lastHistory(long itemId) {
        return jdbc.queryForMap("SELECT * FROM order_item_status_history WHERE order_item_id = ? ORDER BY status_changed_at DESC, order_item_status_history_id DESC LIMIT 1", itemId);
    }

    /** 관리자가 주문을 찾고 상세를 보면 정보주체(주문)가 접속 기록에 남고, 메모는 빈 글 없이 추가만 되는지 검사한다. */
    @Test
    void 주문을_찾고_보면_정보주체가_접속기록에_남고_메모는_추가만() throws Exception {
        long id = order(variant(20000, 10), 1, "CARD");
        pay(id, "CARD");
        String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, id);
        admin("ord01", 3);
        adm(get("/api/admin/orders").param("orderNumber", number), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1)).andExpect(jsonPath("$.rows[0].member_login_id").value("user05"))
                .andExpect(jsonPath("$.rows[0].item_status_names").value("배송준비중"));
        adm(get("/api/admin/orders").param("memberLoginId", "user05").param("itemStatus", "PREPARING"), null)
                .andExpect(jsonPath("$.rows[0].order_id").value(id));
        adm(get("/api/admin/orders/" + id), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.order.address.recipientName").value("받는분")).andExpect(jsonPath("$.statusHistory.length()").value(2));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE admin_id = ? AND data_subject_type_code = 'ORDER' AND data_subject_id = ?",
                Integer.class, adminId, id)).isEqualTo(1);

        adm(post("/api/admin/orders/" + id + "/memos"), "{\"memoContent\":\"전화로 배송 문의, 안내함\"}").andExpect(status().isCreated());
        adm(post("/api/admin/orders/" + id + "/memos"), "{\"memoContent\":\"  \"}").andExpect(jsonPath("$.code").value("INVALID_MEMO"));
        adm(get("/api/admin/orders/" + id), null).andExpect(jsonPath("$.memos[0].memo_content").value("전화로 배송 문의, 안내함"))
                .andExpect(jsonPath("$.memos[0].memo_writer_id").value(adminId));
    }

    /**
     * 관리자가 품절로 일부를 취소하면 처음 배송비를 빼지 않고, 환불·결제취소·상태 이력에 작업자가 남는지 검사한다.
     * 맞지 않는 사유나 사유 글 없는 기타는 막는지도 본다.
     */
    @Test
    void 관리자가_품절로_일부를_취소하면_처음배송비를_빼지않고_작업자가_남음() throws Exception {
        long id = order(variant(30000, 10), 2, "CARD");   // 60,000원 무료 배송
        var k = pay(id, "CARD");
        long item = itemOf(id);
        admin("ord02", 1);
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"PAYMENT_EXPIRED\"}").andExpect(jsonPath("$.code").value("INVALID_CANCEL_REASON"));
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"ETC\"}").andExpect(jsonPath("$.code").value("CANCEL_REASON_REQUIRED"));
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"OUT_OF_STOCK\",\"items\":[{\"orderItemId\":" + item + ",\"quantity\":1}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refund.initialDeliveryFeeDeductionAmount").value(0))
                .andExpect(jsonPath("$.refund.refundAmount").value(30000));
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE order_id = ?", id);
        assertThat(rf).containsEntry("refund_reason_code", "OUT_OF_STOCK").containsEntry("worker_id", adminId).containsEntry("refund_status_code", "DONE");
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE refund_id = ?", rf.get("refund_id"));
        assertThat(c).containsEntry("cancel_actor_code", "ADMIN").containsEntry("worker_id", adminId).containsEntry("cancel_reason_code", "OUT_OF_STOCK");
        long canceled = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ? AND order_item_status_code = 'CANCELED'", Long.class, id);
        assertThat(lastHistory(canceled)).containsEntry("change_actor_code", "ADMIN").containsEntry("worker_id", adminId)
                .containsEntry("change_reason_code", "OUT_OF_STOCK");
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("PARTIAL_CANCELED");
    }

    /** 결제요청키로 결제 줄 하나를 읽어 온다. */
    Map<String, Object> payment(String requestKey) {
        return jdbc.queryForMap("SELECT * FROM payment WHERE payment_request_key = ?", requestKey);
    }

    /** 관리자가 단순 변심으로 일부를 취소하면 손님 취소처럼 처음 배송비를 빼는지 검사한다. */
    @Test
    void 관리자_단순변심_일부취소는_손님취소처럼_처음배송비를_뺌() throws Exception {
        long id = order(variant(30000, 10), 2, "CARD");
        pay(id, "CARD");
        admin("ord03", 3);
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"items\":[{\"orderItemId\":" + itemOf(id) + ",\"quantity\":1}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refund.initialDeliveryFeeDeductionAmount").value(3000))
                .andExpect(jsonPath("$.refund.refundAmount").value(27000));
        assertThat(jdbc.queryForObject("SELECT refund_reason_code FROM refund WHERE order_id = ?", String.class, id)).isEqualTo("CUSTOMER");
    }

    /** 관리자가 입금 전 주문을 취소하면 가상계좌를 닫고, 가상계좌로 결제된 뒤에는 환불계좌가 필요한지 검사한다. */
    @Test
    void 관리자가_입금전_주문을_취소하면_가상계좌를_닫고_가상계좌_결제뒤에는_계좌가_필요함() throws Exception {
        long id = order(variant(20000, 10), 1, "VIRTUAL_ACCOUNT");
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        var k = pay(id, "VIRTUAL_ACCOUNT");
        admin("ord04", 3);
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"OUT_OF_STOCK\"}").andExpect(status().isOk());
        assertThat(payment(k[0]).get("payment_status_code")).isEqualTo("VOIDED");
        assertThat(lastHistory(itemOf(id))).containsEntry("change_actor_code", "ADMIN").containsEntry("worker_id", adminId);
        assertThat(toss.calls).contains("cancel " + k[1] + " null");

        long id2 = order(variant(20000, 10), 1, "VIRTUAL_ACCOUNT");
        var k2 = pay(id2, "VIRTUAL_ACCOUNT");
        toss.deposit(k2[1]);
        as(customer, post("/api/orders/" + id2 + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        adm(post("/api/admin/orders/" + id2 + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"refundAccount\":{\"bankCode\":\"88\",\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refund.refundAmount").value(23000));
        assertThat(toss.lastRefundAccount.accountNumber()).isEqualTo("110123456789");
        adm(get("/api/admin/orders/" + id2), null).andExpect(jsonPath("$.refunds[0].refund_bank_code").value("88"));
    }

    /** 주문 권한이 없는 관리자는 주문을 못 보고, 출고된 상품은 취소할 수 없는지 검사한다. */
    @Test
    void 주문_권한이_없으면_못보고_출고된_상품은_못취소() throws Exception {
        long id = order(variant(20000, 10), 1, "CARD");
        pay(id, "CARD");
        admin("ord05", 2);   // 상품 역할
        adm(get("/api/admin/orders"), null).andExpect(status().isForbidden());
        admin("ord06", 3);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'SHIPPING' WHERE order_id = ?", id);
        adm(post("/api/admin/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_CANCELABLE"));
    }
}
