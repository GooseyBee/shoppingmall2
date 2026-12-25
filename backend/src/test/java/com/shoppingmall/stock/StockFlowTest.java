package com.shoppingmall.stock;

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
import com.shoppingmall.payment.FakeGateway;

/**
 * 재고 시험(5-13). 불량·폐기·실사, 모자랄 때 늦은 주문부터 부족, 기다리기(재고대기)·품절 취소, 재입고 때 되돌림. 대행사는 가짜.
 * @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StockFlowTest {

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
    /** 관리자 화면에서 단품 재고를 바꾸는 요청(입고·불량·폐기·실사 등 종류와 개수)을 보냄 */
    ResultActions stockChange(long v, String type, int q) throws Exception {
        return adm(post("/api/admin/product-variants/" + v + "/stock-changes"), "{\"type\":\"" + type + "\",\"quantity\":" + q + "}");
    }

    /** 단품의 재고·잡아 둔 개수·묶인 개수를 DB에서 읽어 돌려줌 */
    Map<String, Object> variantRow(long v) {
        return jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ?", v);
    }

    /** 주문상품의 지금 상태 코드를 돌려줌 */
    String itemStatus(long itemId) {
        return jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_item_id = ?", String.class, itemId);
    }

    /** 불량·폐기·실사는 재고 메뉴 권한이 있어야 하고 남은·묶인 개수 안에서만 되며, 바뀐 것은 작업자와 함께 이력에 남아야 함. 재고 알림 기준도 확인 */
    @Test
    void 불량_폐기_실사는_묶인개수_안에서만_되고_작업자와_함께_이력에_남음() throws Exception {
        long v = variant(20000, 10);
        admin("stk03", 3);   // 상담 역할은 재고 메뉴 없음
        adm(get("/api/admin/stock"), null).andExpect(status().isForbidden());
        admin("stk02", 2);
        adm(get("/api/admin/stock").param("view", "MISMATCH").param("keyword", "ZOV" + jdbc.queryForObject("SELECT product_id FROM product_variant WHERE product_variant_id = ?", Long.class, v)), null)
                .andExpect(jsonPath("$.rows[0].mismatch").value(true));   // 시험 단품은 이력 없이 개수만 넣어 합계와 다름(정기 점검 보기)
        stockChange(v, "DFCT", 11).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_STOCK"));
        stockChange(v, "DFCT", 2).andExpect(status().isOk()).andExpect(jsonPath("$.held_quantity").value(2)).andExpect(jsonPath("$.available_quantity").value(8));
        stockChange(v, "DISP", 3).andExpect(jsonPath("$.code").value("NOT_ENOUGH_HELD"));
        stockChange(v, "DISP", 1).andExpect(jsonPath("$.stock_quantity").value(9)).andExpect(jsonPath("$.held_quantity").value(1));
        stockChange(v, "ADJ", 0).andExpect(jsonPath("$.code").value("COUNT_BELOW_HELD"));   // ★2 A
        stockChange(v, "ADJ", 9).andExpect(status().isOk());   // 맞으면 기록 안 함
        stockChange(v, "ADJ", 7).andExpect(jsonPath("$.stock_quantity").value(7));
        stockChange(v, "BAD", 1).andExpect(jsonPath("$.code").value("INVALID_CHANGE_TYPE"));
        assertThat(jdbc.queryForList("SELECT CONCAT(stock_change_reason_code, ' ', stock_change_quantity, ' ', held_change_quantity, ' ', worker_id = " + adminId
                + ", ' ', order_id IS NULL) FROM stock_change_history WHERE product_variant_id = ? ORDER BY stock_change_id", String.class, v))
                .containsExactly("DFCT 0 2 1 1", "DISP -1 -1 1 1", "ADJ -2 0 1 1");
        adm(put("/api/admin/product-variants/" + v + "/stock-alert"), "{\"quantity\":6}").andExpect(status().isOk());
        adm(get("/api/admin/stock").param("view", "ALERT").param("keyword", "ZOV"), null)
                .andExpect(jsonPath("$.rows[?(@.product_variant_id == " + v + ")].available_quantity").value(6));
        adm(put("/api/admin/product-variants/" + v + "/stock-alert"), "{\"quantity\":-1}").andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
    }

    /** 실사로 재고가 모자라면 늦은 주문이 부족으로 잡히고, 손님이 기다리기를 고르면 재고대기가 되었다가 재입고로 충분해지면 준비중으로 돌아와야 함 */
    @Test
    void 실사로_모자라면_늦은주문이_부족이고_손님이_기다리기를_고르면_재입고때_되돌아옴() throws Exception {
        long v = variant(20000, 3);
        long o1 = order(v, 1, "CARD");
        pay(o1, "CARD");
        long o2 = order(v, 2, "CARD");
        pay(o2, "CARD");
        long i1 = itemOf(o1), i2 = itemOf(o2);
        admin("stk11", 1);
        stockChange(v, "ADJ", 1).andExpect(jsonPath("$.short_quantity").value(2))
                .andExpect(jsonPath("$.shortItems.length()").value(1)).andExpect(jsonPath("$.shortItems[0].order_item_id").value(i2));
        as(customer, get("/api/orders/" + o1 + "/shortages"), null).andExpect(jsonPath("$.length()").value(0));
        as(customer, get("/api/orders/" + o2 + "/shortages"), null).andExpect(jsonPath("$[0].shortQuantity").value(2)).andExpect(jsonPath("$[0].canWait").value(true));
        adm(get("/api/admin/orders/" + o2), null).andExpect(jsonPath("$.shortages[0].orderItemId").value(i2));

        as(customer, post("/api/orders/" + o1 + "/items/" + i1 + "/backorder"), null).andExpect(jsonPath("$.code").value("NOT_SHORT"));
        as(customer, post("/api/orders/" + o2 + "/items/" + i2 + "/backorder"), null).andExpect(status().isOk()).andExpect(jsonPath("$.orderItemId").value(i2));
        assertThat(itemStatus(i2)).isEqualTo("BACKORDERED");
        assertThat(lastHistory(i2)).containsEntry("previous_status_code", "PREPARING").containsEntry("change_actor_code", "CUSTOMER")
                .containsEntry("change_reason_code", "OUT_OF_STOCK");
        assertThat(variantRow(v)).containsEntry("reserved_quantity", 3);   // 잡아 둔 개수는 그대로(D257)
        as(customer, get("/api/orders/" + o2 + "/shortages"), null).andExpect(jsonPath("$.length()").value(0));
        adm(get("/api/admin/stock").param("view", "BACKORDERED").param("keyword", "ZOV"), null)
                .andExpect(jsonPath("$.rows[?(@.product_variant_id == " + v + ")].backordered_quantity").value(2));

        stockChange(v, "IN", 1).andExpect(status().isOk());   // 남는 개수 1 < 2: 아직
        assertThat(itemStatus(i2)).isEqualTo("BACKORDERED");
        stockChange(v, "IN", 1).andExpect(jsonPath("$.backorderedItems.length()").value(0));
        assertThat(itemStatus(i2)).isEqualTo("PREPARING");
        assertThat(lastHistory(i2)).containsEntry("change_actor_code", "SYSTEM").containsEntry("previous_status_code", "BACKORDERED");
    }

    /** 일부만 모자라면 관리자가 모자란 만큼 나눈 줄로 재고대기를 걸고, 품절 취소는 모자란 줄에만 되어야 함 */
    @Test
    void 일부만_모자라면_관리자가_나눈줄로_재고대기하고_품절취소는_모자란것만() throws Exception {
        long v = variant(20000, 3);
        long o = order(v, 3, "CARD");
        pay(o, "CARD");
        long it = itemOf(o);
        admin("stk21", 2);
        stockChange(v, "DFCT", 1).andExpect(jsonPath("$.short_quantity").value(1));
        adm(post("/api/admin/orders/" + o + "/items/" + it + "/backorder"), null).andExpect(status().isForbidden());   // 주문 메뉴 권한 필요
        admin("stk22", 1);
        long back = ((Number) JsonPath.read(body(adm(post("/api/admin/orders/" + o + "/items/" + it + "/backorder"), null).andExpect(status().isOk())),
                "$.orderItemId")).longValue();
        assertThat(back).isNotEqualTo(it);
        assertThat(jdbc.queryForMap("SELECT order_quantity, origin_order_item_id, order_item_status_code FROM order_item WHERE order_item_id = ?", back))
                .containsEntry("order_quantity", 1).containsEntry("order_item_status_code", "BACKORDERED");
        assertThat(jdbc.queryForObject("SELECT order_quantity FROM order_item WHERE order_item_id = ?", Integer.class, it)).isEqualTo(2);
        assertThat(lastHistory(back)).containsEntry("change_actor_code", "ADMIN").containsEntry("change_reason_code", "OUT_OF_STOCK");
        assertThat(((Number) lastHistory(back).get("worker_id")).longValue()).isEqualTo(adminId);

        as(customer, post("/api/orders/" + o + "/cancel"), "{\"reasonCode\":\"OUT_OF_STOCK\",\"items\":[{\"orderItemId\":" + it + ",\"quantity\":1}]}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_OUT_OF_STOCK"));
        as(customer, post("/api/orders/" + o + "/cancel"), "{\"reasonCode\":\"OUT_OF_STOCK\",\"items\":[{\"orderItemId\":" + back + ",\"quantity\":1}]}")
                .andExpect(status().isOk());
        assertThat(itemStatus(back)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT refund_reason_code FROM refund WHERE order_id = ?", String.class, o)).isEqualTo("OUT_OF_STOCK");
        assertThat(variantRow(v)).containsEntry("reserved_quantity", 2);
    }
}
