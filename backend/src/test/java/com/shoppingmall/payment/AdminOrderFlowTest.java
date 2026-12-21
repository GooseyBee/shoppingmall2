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
    @Autowired PasswordEncoder encoder;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession customer = new MockHttpSession();
    MockHttpSession admin;
    long adminId;
    int seq;

    @BeforeEach
    void setUp() {
        toss.reset();
    }

    ResultActions as(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        var r = as(admin, b, json);
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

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

    long order(long variantId, int qty, String method) throws Exception {
        as(customer, post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"" + method
                + "\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\","
                + "\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}";
        return ((Number) JsonPath.read(body(as(customer, post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    String[] pay(long orderId, String method) throws Exception {
        String started = body(as(customer, post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"" + method + "\"}").andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        String pk = "pk_" + UUID.randomUUID();
        as(customer, post("/api/payments/confirm"), "{\"paymentKey\":\"" + pk + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}").andExpect(status().isOk());
        return new String[] {key, pk};
    }

    long itemOf(long orderId) {
        return jdbc.queryForObject("SELECT MIN(order_item_id) FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    Map<String, Object> lastHistory(long itemId) {
        return jdbc.queryForMap("SELECT * FROM order_item_status_history WHERE order_item_id = ? ORDER BY status_changed_at DESC, order_item_status_history_id DESC LIMIT 1", itemId);
    }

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

    Map<String, Object> payment(String requestKey) {
        return jdbc.queryForMap("SELECT * FROM payment WHERE payment_request_key = ?", requestKey);
    }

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
