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
 * 관리자 결제 관리 시험(5-12). 실패한 결제취소 다시 시도, 가상계좌 환불 실패는 다시 보내지 않음, 결제보류·해제·전액 취소 때 자동 해제. 대행사는 가짜.
 * @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminPaymentFlowTest {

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
    @Autowired PasswordEncoder encoder;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession customer = new MockHttpSession();
    MockHttpSession admin;
    long adminId;
    int seq;

    /** 시험마다 가짜 결제대행사의 기록과 설정을 처음 상태로 되돌림 */
    @BeforeEach
    void setUp() {
        toss.reset();
    }

    /** 주어진 세션으로 요청을 보내는 도우미(JSON이 있으면 본문에 담음) */
    ResultActions as(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    /** 관리자 세션으로 요청을 보내고, 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        var r = as(admin, b, json);
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 응답 본문 글을 꺼내 돌려줌 */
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

    /** 주어진 가격·재고로 판매 중인 시험 상품과 단품을 만들고 단품 번호를 돌려줌 */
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

    /** user05로 로그인해 단품을 수량만큼, 주어진 결제수단으로 주문하고 주문 번호를 돌려줌 */
    long order(long variantId, int qty, String method) throws Exception {
        as(customer, post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"" + method
                + "\",\"items\":[{\"productVariantId\":" + variantId + ",\"quantity\":" + qty + "}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\","
                + "\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}";
        return ((Number) JsonPath.read(body(as(customer, post("/api/orders"), json).andExpect(status().isCreated())), "$.orderId")).longValue();
    }

    /** 주문의 결제를 시작하고 가짜 대행사로 승인까지 마친 뒤 {결제요청키, paymentKey}를 돌려줌 */
    String[] pay(long orderId, String method) throws Exception {
        String started = body(as(customer, post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"" + method + "\"}").andExpect(status().isCreated()));
        String key = JsonPath.read(started, "$.paymentRequestKey");
        int amount = JsonPath.read(started, "$.amount");
        String pk = "pk_" + UUID.randomUUID();
        as(customer, post("/api/payments/confirm"), "{\"paymentKey\":\"" + pk + "\",\"orderId\":\"" + key + "\",\"amount\":" + amount + "}").andExpect(status().isOk());
        return new String[] {key, pk};
    }

    /** 주문의 첫 주문상품 번호를 돌려줌 */
    long itemOf(long orderId) {
        return jdbc.queryForObject("SELECT MIN(order_item_id) FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    /** 주문상품의 가장 최근 상태 이력 한 줄을 돌려줌 */
    Map<String, Object> lastHistory(long itemId) {
        return jdbc.queryForMap("SELECT * FROM order_item_status_history WHERE order_item_id = ? ORDER BY status_changed_at DESC, order_item_status_history_id DESC LIMIT 1", itemId);
    }

    /** 주문의 가장 최근 환불 번호를 돌려줌 */
    long refundOf(long orderId) {
        return jdbc.queryForObject("SELECT MAX(refund_id) FROM refund WHERE order_id = ?", Long.class, orderId);
    }

    /** 대행사가 결제취소를 거절해 환불이 실패하면, 권한 있는 관리자가 확인 내용을 적고 새 키로 다시 보내 환불이 끝나야 함(확인 내용 없거나 이미 끝났으면 거절) */
    @Test
    void 실패한_결제취소는_확인내용을_적고_새키로_다시_보내면_환불이_끝남() throws Exception {
        long id = order(variant(20000, 10), 1, "CARD");
        pay(id, "CARD");
        toss.cancelFails = true;
        as(customer, post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}");
        long rid = refundOf(id);
        assertThat(jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE refund_id = ?", String.class, rid)).isEqualTo("FAILED");
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE refund_id = ?", rid);
        assertThat(c.get("cancel_status_code")).isEqualTo("FAILED");
        long cid = ((Number) c.get("payment_cancel_id")).longValue();
        String firstKey = (String) c.get("cancel_request_key");

        admin("pay02", 2);   // 상품 역할은 결제 메뉴 권한 없음
        adm(get("/api/admin/refunds"), null).andExpect(status().isForbidden());
        admin("pay01", 1);
        adm(get("/api/admin/refunds").param("view", "FAILED"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[?(@.refund_id == " + rid + ")].cancels[0].cancel_failure_code").value("FAILED_INTERNAL_SYSTEM_PROCESSING"));
        adm(post("/api/admin/refunds/" + rid + "/cancels/" + cid + "/retry"), "{\"checkContent\":\" \"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHECK_CONTENT_REQUIRED"));

        toss.cancelFails = false;
        adm(post("/api/admin/refunds/" + rid + "/cancels/" + cid + "/retry"), "{\"checkContent\":\"토스 고객센터에 일시 장애 확인\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.refundStatusCode").value("DONE"));
        var after = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_cancel_id = ?", cid);
        assertThat(after.get("cancel_status_code")).isEqualTo("DONE");
        assertThat(after.get("cancel_attempt_count")).isEqualTo(2);
        assertThat(after.get("cancel_request_key")).isNotEqualTo(firstKey);   // 새 키(★1 A)
        assertThat(((Number) after.get("updated_by")).longValue()).isEqualTo(adminId);
        assertThat(toss.cancelKeys).hasSize(2).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE admin_id = ? AND lookup_condition_content LIKE '%토스 고객센터에 일시 장애 확인%'",
                Integer.class, adminId)).isEqualTo(1);
        adm(post("/api/admin/refunds/" + rid + "/cancels/" + cid + "/retry"), "{\"checkContent\":\"또\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_RETRYABLE"));
    }

    /** 가상계좌 환불이 대행사에서 실패한 환불은 관리자 확인 필요로 보이고, 다시 보내기는 거절되어야 함 */
    @Test
    void 가상계좌_환불이_실패한_환불은_다시_보내지_않고_관리자_확인_필요로_보임() throws Exception {
        toss.confirmMode = Mode.VIRTUAL_ACCOUNT;
        long id = order(variant(20000, 10), 1, "VIRTUAL_ACCOUNT");
        var k = pay(id, "VIRTUAL_ACCOUNT");
        toss.deposit(k[1]);
        as(customer, post("/api/orders/" + id + "/payments/refresh"), null).andExpect(jsonPath("$.paymentStatusCode").value("PAID"));
        toss.vaRefundStatus = "FAILED";
        as(customer, post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"refundAccount\":{\"bankCode\":\"88\","
                + "\"accountNumber\":\"110123456789\",\"holderName\":\"홍길동\"}}").andExpect(status().isOk());
        long rid = refundOf(id);
        long cid = jdbc.queryForObject("SELECT payment_cancel_id FROM payment_cancel WHERE refund_id = ?", Long.class, rid);
        admin("pay03", 1);
        adm(get("/api/admin/refunds").param("view", "FAILED"), null)
                .andExpect(jsonPath("$.rows[?(@.refund_id == " + rid + ")].va_refund_failed").value(1));
        adm(post("/api/admin/refunds/" + rid + "/cancels/" + cid + "/retry"), "{\"checkContent\":\"계좌 확인\"}")
                .andExpect(status().isConflict());
    }

    /** 결제보류는 사유를 적어야 걸리고 두 번 걸 수 없으며, 사유를 적어 풀고, 전액 취소하면 저절로 풀려야 함(조건 120) */
    @Test
    void 결제보류는_사유를_적어_걸고_풀며_전액_취소하면_저절로_풀림() throws Exception {
        long id = order(variant(20000, 10), 1, "CARD");
        var k = pay(id, "CARD");
        admin("pay04", 1);
        adm(post("/api/admin/orders/" + id + "/holds"), "{\"reasonContent\":\"\"}").andExpect(jsonPath("$.code").value("INVALID_HOLD_REASON"));
        long hid = ((Number) JsonPath.read(body(adm(post("/api/admin/orders/" + id + "/holds"), "{\"reasonContent\":\"도난 카드 의심\"}")
                .andExpect(status().isCreated())), "$.paymentHoldId")).longValue();
        adm(post("/api/admin/orders/" + id + "/holds"), "{\"reasonContent\":\"또\"}").andExpect(jsonPath("$.code").value("ALREADY_HELD"));
        adm(get("/api/admin/orders/" + id), null).andExpect(jsonPath("$.holds[0].hold_reason_content").value("도난 카드 의심"));
        adm(post("/api/admin/payment-holds/" + hid + "/release"), "{\"reasonContent\":\"본인 확인됨\"}").andExpect(status().isOk());
        var h = jdbc.queryForMap("SELECT * FROM payment_hold WHERE payment_hold_id = ?", hid);
        assertThat(((Number) h.get("release_worker_id")).longValue()).isEqualTo(adminId);
        assertThat(h.get("release_reason_content")).isEqualTo("본인 확인됨");
        adm(post("/api/admin/payment-holds/" + hid + "/release"), "{\"reasonContent\":\"또\"}").andExpect(jsonPath("$.code").value("ALREADY_RELEASED"));

        long hid2 = ((Number) JsonPath.read(body(adm(post("/api/admin/orders/" + id + "/holds"), "{\"reasonContent\":\"다시 의심\"}")
                .andExpect(status().isCreated())), "$.paymentHoldId")).longValue();
        as(customer, post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        var h2 = jdbc.queryForMap("SELECT * FROM payment_hold WHERE payment_hold_id = ?", hid2);
        assertThat(h2.get("hold_released_at")).isNotNull();   // 조건 120
        assertThat(h2.get("release_worker_id")).isNull();
        assertThat(h2.get("release_reason_content")).isEqualTo("전액 취소");
    }
}
