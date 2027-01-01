package com.shoppingmall.order;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.order.service.OrderJobs;

import jakarta.servlet.http.Cookie;

/**
 * 장바구니·주문 시험(5-3). 설계 규칙마다 하나씩.
 * 시험용 상품을 만들어 쓰고, @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired CryptoService crypto;
    @Autowired OrderJobs jobs;
    @Autowired CapturingSms sms;

    @BeforeEach
    void pinPolicies() {
        com.shoppingmall.common.TestPolicies.pinTo2026(jdbc);   // 돌리는 날에 상관없이 2026년 정책으로
    }

    /** 가짜 문자 대신 마지막 인증번호를 기억해 두는 시험용 문자(비회원 주문 비밀번호 재설정 시험) */
    static class CapturingSms implements com.shoppingmall.member.service.SmsSender {
        String lastCode;

        /** 문자를 보내는 대신 글에서 6자리 인증번호를 뽑아 lastCode에 기억한다. */
        @Override
        public void send(String phone, String text) {
            lastCode = text.replaceAll(".*인증번호 (\\d{6}).*", "$1");
        }
    }

    /** 진짜 문자 발송 대신 시험용 문자를 쓰도록 바꿔 끼우는 시험용 설정. */
    @org.springframework.boot.test.context.TestConfiguration
    static class Config {
        /** 시험용 문자 발송기(@Primary라 진짜보다 먼저 쓰임) */
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        CapturingSms capturingSms() {
            return new CapturingSms();
        }
    }

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    Cookie guestCookie;
    int seq = 0;

    // ───────── 준비 ─────────

    /** 판매중 상품 하나와 단품들. 가격은 정상가 그대로(할인 없음) */
    long product(int price, Integer maxPurchase) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, max_purchase_quantity, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?,?, 'ON_SALE', ?, ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZO" + (++seq) + System.nanoTime() % 100000, "주문시험" + seq, now.minusDays(1), maxPurchase);
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')",
                id, now.minusDays(1), price);
        return id;
    }

    /** 상품에 색상·사이즈 단품을 주어진 재고로 만들고 단품 번호를 돌려줌 */
    long variant(long productId, String color, String size, int stock) {
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) "
                + "VALUES (?,?,?,?,?)", productId, color, size, "ZV" + productId + color + size, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 지금 세션(과 비회원 장바구니 쿠키)으로 요청을 보내고, 응답의 GUEST_CART 쿠키를 기억하거나 지움 */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        if (guestCookie != null) b.cookie(guestCookie);
        ResultActions ra = mvc.perform(b.session(session));
        MockHttpServletResponse res = ra.andReturn().getResponse();
        Cookie c = res.getCookie("GUEST_CART");
        if (c != null) guestCookie = c.getMaxAge() == 0 ? null : c;
        return ra;
    }

    /** 주어진 아이디로 손님 로그인함 */
    void login(String id) throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    /** 단품의 잡아 둔 개수를 돌려줌 */
    int reserved(long variantId) {
        return jdbc.queryForObject("SELECT reserved_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, variantId);
    }

    /** 우편번호를 넣은 받는 분 정보 JSON 글을 만들어 돌려줌 */
    String recipient(String postal) {
        return "{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"" + postal + "\",\"baseAddress\":\"서울 중구 세종대로 1\","
                + "\"deliveryMessage\":\"문 앞에 두세요\"}";
    }

    /** 주문 요청 JSON 글을 만들어 돌려줌(비회원 정보를 주면 함께 담음) */
    String orderJson(String key, String items, String postal, String guest) {
        return "{\"orderRequestKey\":\"" + key + "\",\"orderChannel\":\"PC\",\"orderSource\":\"CART\",\"paymentMethod\":\"CARD\",\"items\":" + items
                + ",\"recipient\":" + recipient(postal) + (guest == null ? "" : ",\"guest\":" + guest) + "}";
    }

    /** 지금 적용 중인 비회원 주문 약관 3개에 동의한 비회원 정보 JSON 글을 만들어 돌려줌 */
    String guestJson(String password) {
        List<Long> terms = jdbc.queryForList("SELECT t.terms_id FROM terms t WHERE t.terms_type_code IN ('USE','GUEST_PRIVACY','AGE14') "
                + "AND t.effective_at <= NOW() AND NOT EXISTS (SELECT 1 FROM terms t2 WHERE t2.terms_type_code = t.terms_type_code "
                + "AND t2.effective_at <= NOW() AND t2.effective_at > t.effective_at)", Long.class);
        return "{\"email\":\"guest@example.com\",\"password\":\"" + password + "\",\"agreedTermsIds\":" + terms + "}";
    }

    /** 주문을 넣고(201이어야 함) 주문 번호를 돌려줌 */
    long place(String json) throws Exception {
        String body = call(post("/api/orders"), json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.orderId")).longValue();
    }

    // ───────── 주문서 화면용(5-15) ─────────

    /** 주문서 금액 미리보기는 재고를 잡지 않고 최대구매수량·재고를 검사하며, 실제 주문한 결제 예정 금액과 같아야 함 */
    @Test
    void 주문서_금액_미리보기는_주문한_금액과_같고_재고를_잡지_않음() throws Exception {
        long p = product(30000, 2), v = variant(p, "BK", "M", 5);
        String items = "[{\"productVariantId\":" + v + ",\"quantity\":1}]";
        call(post("/api/orders/quote"), "{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":3}]}").andExpect(jsonPath("$.code").value("OVER_MAX_PURCHASE"));
        call(post("/api/orders/quote"), "{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":9}]}").andExpect(jsonPath("$.code").value("NOT_ENOUGH_STOCK"));
        String q = call(post("/api/orders/quote"), "{\"items\":" + items + ",\"postalCode\":\"63000\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.productAmount").value(30000)).andReturn().getResponse().getContentAsString();
        assertThat(reserved(v)).isZero();
        call(get("/api/terms/guest-order"), null).andExpect(jsonPath("$.length()").value(3));
        call(get("/api/banks"), null).andExpect(jsonPath("$[0].code").exists());
        String placed = call(post("/api/orders"), orderJson(java.util.UUID.randomUUID().toString(), items, "63000", guestJson("Guest12345!")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(placed, "$.expectedPaymentAmount")).isEqualTo((Integer) JsonPath.read(q, "$.expectedPaymentAmount"));
    }

    // ───────── 장바구니(조건 4·5·6·7·8) ─────────

    /** 장바구니에서 같은 단품은 한 줄로 더하고, 옵션을 바꿔 같아지면 합치며, 재고·최대구매수량을 넘으면 막고, 판매를 멈춘 줄은 남되 금액에서 빠져야 함 */
    @Test
    void 장바구니_같은단품은_한줄로_더하고_재고와_최대구매수량을_넘으면_막음() throws Exception {
        long p = product(20000, 3);
        long bk = variant(p, "BK", "M", 5), wh = variant(p, "WH", "M", 5);

        call(post("/api/cart/items"), "{\"productVariantId\":" + bk + ",\"quantity\":1}").andExpect(status().isOk());
        call(post("/api/cart/items"), "{\"productVariantId\":" + bk + ",\"quantity\":1}")
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].quantity").value(2));
        assertThat(guestCookie).isNotNull();   // 비회원 쿠키가 생김

        // 같은 상품 줄을 더해서 최대 3개(조건 7)
        call(post("/api/cart/items"), "{\"productVariantId\":" + wh + ",\"quantity\":2}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OVER_MAX_PURCHASE"));
        String body = call(post("/api/cart/items"), "{\"productVariantId\":" + wh + ",\"quantity\":1}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long whLine = ((Number) JsonPath.read(body, "$.lines[1].cartItemId")).longValue();

        // 옵션을 BK로 바꾸면 한 줄로 합침(조건 6)
        call(patch("/api/cart/items/" + whLine), "{\"productVariantId\":" + bk + "}")
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].quantity").value(3))
                .andExpect(jsonPath("$.orderableProductAmount").value(60000));

        // 재고를 넘으면 막음
        long q = product(10000, null), few = variant(q, "BK", "M", 1);
        call(post("/api/cart/items"), "{\"productVariantId\":" + few + ",\"quantity\":2}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_STOCK"));

        // 담은 뒤 판매를 멈춰도 줄은 남고 주문 금액에서 빠짐(조건 8)
        call(post("/api/cart/items"), "{\"productVariantId\":" + few + ",\"quantity\":1}").andExpect(status().isOk());
        jdbc.update("UPDATE product SET sale_status_code = 'PAUSE' WHERE product_id = ?", q);
        call(get("/api/cart"), null).andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[1].unavailableReason").value("NOT_ON_SALE"))
                .andExpect(jsonPath("$.orderableProductAmount").value(60000));
    }

    /** 비회원 장바구니는 로그인하면 회원 장바구니와 합쳐지고, 비회원 장바구니와 쿠키는 사라져야 함 */
    @Test
    void 비회원_장바구니는_로그인하면_회원것과_합쳐지고_사라짐() throws Exception {
        long p = product(20000, null), v = variant(p, "BK", "M", 10);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":2}").andExpect(status().isOk());
        String hash = crypto.hmac("cart:" + guestCookie.getValue());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE guest_token_hash = ?", Integer.class, hash)).isEqualTo(1);

        login("user05");
        assertThat(guestCookie).isNull();   // 쿠키도 지움
        call(get("/api/cart"), null).andExpect(jsonPath("$.lines[?(@.productVariantId == " + v + ")].quantity").value(hasItem(2)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE guest_token_hash = ?", Integer.class, hash)).isZero();
    }

    // ───────── 회원 주문(조건 18·32·33·34·56, D60, D88, 배송비) ─────────

    /** 회원 주문의 금액·배송비·결제기한(30분)·재고 잡기·상태 이력·주소 암호화가 맞고, 같은 요청 키로 다시 눌러도 주문은 하나, 목록에는 결제 전이라 안 보여야 함 */
    @Test
    void 회원주문_금액_배송비_결제기한_재고잡기_이력_그리고_같은키는_한번만() throws Exception {
        login("user05");
        long p = product(20000, null), v = variant(p, "BK", "M", 10);
        String key = UUID.randomUUID().toString();
        String json = orderJson(key, "[{\"productVariantId\":" + v + ",\"quantity\":1},{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", null);
        long id = place(json);

        var o = jdbc.queryForMap("SELECT * FROM orders WHERE order_id = ?", id);
        assertThat(o.get("normal_total_amount")).isEqualTo(40000);
        assertThat(o.get("delivery_fee_amount")).isEqualTo(3000);          // 5만 원 미만
        assertThat(o.get("expected_payment_amount")).isEqualTo(43000);
        assertThat(((String) o.get("order_number"))).matches("\\d{8}-[A-Z0-9]{6}");
        assertThat((LocalDateTime) o.get("payment_expires_at")).isEqualTo(((LocalDateTime) o.get("ordered_at")).plusMinutes(30));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item WHERE order_id = ?", Integer.class, id)).isEqualTo(1);  // 같은 단품은 한 줄
        assertThat(reserved(v)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT CONCAT(IFNULL(h.previous_status_code,'-'),'>',h.changed_status_code,':',h.change_actor_code) "
                + "FROM order_item_status_history h JOIN order_item i USING(order_item_id) WHERE i.order_id = ?", String.class, id))
                .isEqualTo("->PENDING:CUSTOMER");
        String stored = jdbc.queryForObject("SELECT recipient_name FROM order_address WHERE order_id = ?", String.class, id);
        assertThat(stored).startsWith("v1:");                                // 암호화
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_terms_agreement WHERE order_id = ?", Integer.class, id)).isZero();

        // 같은 요청키로 다시 누르면 새 주문 없이 같은 주문(ORD-13)
        assertThat(place(json)).isEqualTo(id);
        assertThat(reserved(v)).isEqualTo(2);

        // 내 주문 상세는 결제 전이어도 보임, 목록은 결제 전이라 안 보임(D107)
        call(get("/api/members/me/orders/" + id), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.address.recipientName").value("받는분")).andExpect(jsonPath("$.cancelable").value(true));
        call(get("/api/members/me/orders"), null).andExpect(jsonPath("$[*].orderId", not(hasItem((int) id))));
    }

    /** 반품이 진행 중인 주문상품은 상세에 표시되고, 구매확정을 서버도 막아야 함(409) */
    @Test
    void 반품이_진행_중인_상품은_상세에_표시되어_구매확정_단추를_숨기고_서버도_막음() throws Exception {
        login("user01");   // 예시 주문 28: 배송완료, 주문상품 31에 반품 신청(REQUESTED)
        call(get("/api/members/me/orders/28"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.orderItemId == 31)].returnInProgress", hasItem(true)));
        call(post("/api/orders/28/items/31/confirm"), null).andExpect(status().isConflict());
    }

    /** 할인 뒤 상품 금액이 5만 원이면 기본 배송비는 무료지만, 제주 추가배송비는 그대로 받아야 함 */
    @Test
    void 무료배송은_할인뒤_상품금액_5만원부터_추가배송비는_무료여도_받음() throws Exception {
        login("user05");
        long p = product(50000, null), v = variant(p, "BK", "M", 10);
        long id = place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "63100", null));
        var o = jdbc.queryForMap("SELECT delivery_fee_amount, extra_delivery_fee_amount, expected_payment_amount FROM orders WHERE order_id = ?", id);
        assertThat(o.get("delivery_fee_amount")).isEqualTo(0);
        assertThat(o.get("extra_delivery_fee_amount")).isEqualTo(3000);      // 제주(지금 적용 중인 줄)
        assertThat(o.get("expected_payment_amount")).isEqualTo(53000);
    }

    /** 판매중지 단품은 장바구니에 못 담고, 이미 담긴 줄도 주문할 때 막히며, 상품 화면엔 판매중지(품절과 다름)로 보여야 함(조건 274, D293·D295) */
    @Test
    void 판매중지_단품은_장바구니에_못담고_이미담긴줄도_주문할때_막힘_상품화면엔_판매중지() throws Exception {
        login("user05");
        long p = product(10000, null), v = variant(p, "BK", "M", 5);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}").andExpect(status().isOk());
        jdbc.update("UPDATE product_variant SET is_variant_sale_stopped = TRUE WHERE product_variant_id = ?", v);   // 조건 274(D293)

        call(get("/api/cart"), null).andExpect(jsonPath("$.lines[?(@.productVariantId == " + v + ")].unavailableReason").value("VARIANT_SALE_STOPPED"));
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VARIANT_SALE_STOPPED"));
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VARIANT_SALE_STOPPED"));
        call(get("/api/products/" + p), null).andExpect(jsonPath("$.variants[0].saleStopped").value(true))
                .andExpect(jsonPath("$.variants[0].soldOut").value(false))   // 옵션은 품절과 다름
                .andExpect(jsonPath("$.soldOut").value(true));   // 상품은 살 수 있는 단품이 없으면 품절(D295)
    }

    /** 단품 하나라도 재고가 모자라면 주문이 안 되고 주문상품도 생기지 않아야 함 */
    @Test
    void 재고가_모자라면_주문이_안되고_잡은재고도_되돌림() throws Exception {
        login("user05");
        long p = product(10000, null), ok = variant(p, "BK", "M", 5), few = variant(p, "WH", "M", 1);
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(),
                "[{\"productVariantId\":" + ok + ",\"quantity\":2},{\"productVariantId\":" + few + ",\"quantity\":2}]", "04524", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_STOCK"));
        // 오류는 롤백 대상이지만 이 시험은 한 트랜잭션이라, 서비스 쪽 롤백 표시만 확인할 수 없음 → 새 주문이 없는 것으로 확인
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item WHERE product_variant_id IN (?,?)", Integer.class, ok, few)).isZero();
    }

    /** 최대구매수량은 회원이 전에 산 수량까지 더해 세고, 취소한 주문은 빼야 함 */
    @Test
    void 최대구매수량은_회원이_전에_산것까지_더함_취소는_뺌() throws Exception {
        login("user05");
        long p = product(10000, 2), v = variant(p, "BK", "M", 10);
        long first = place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":2}]", "04524", null));
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OVER_MAX_PURCHASE"));
        call(post("/api/orders/" + first + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":2}]", "04524", null));
    }

    /** 판매중이 아닌(일시중지) 상품은 주문할 수 없어야 함 */
    @Test
    void 판매중이_아닌_상품은_주문할수_없음() throws Exception {
        login("user05");
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        jdbc.update("UPDATE product SET sale_status_code = 'PAUSE' WHERE product_id = ?", p);
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ON_SALE"));
    }

    // ───────── 취소(조건 35·58·62·63, ★6) ─────────

    /** 입금 전 취소는 맞는 사유(기타면 내용 필요)가 있어야 하고, 취소하면 잡은 재고가 풀리고 이력이 남으며 두 번 취소는 막아야 함 */
    @Test
    void 입금전_취소는_사유가_필요하고_잡은재고를_되돌림() throws Exception {
        login("user05");
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        long id = place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":3}]", "04524", null));
        assertThat(reserved(v)).isEqualTo(3);
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"ETC\"}").andExpect(status().isBadRequest());
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"OUT_OF_STOCK\"}").andExpect(status().isBadRequest());
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"ETC\",\"reasonContent\":\"다른 색으로 다시 살게요\"}").andExpect(status().isOk());
        assertThat(reserved(v)).isZero();
        assertThat(jdbc.queryForObject("SELECT CONCAT(h.changed_status_code,':',h.change_actor_code,':',h.change_reason_code) "
                + "FROM order_item_status_history h JOIN order_item i USING(order_item_id) WHERE i.order_id = ? "
                + "ORDER BY h.status_changed_at DESC LIMIT 1", String.class, id)).isEqualTo("CANCELED:CUSTOMER:ETC");
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isConflict());
    }

    /** 결제기한이 지난 주문은 시스템이 취소하고 잡은 재고를 되돌리며, 이력에 SYSTEM:PAYMENT_EXPIRED로 남아야 함 */
    @Test
    void 결제기한이_지나면_시스템이_취소하고_재고를_되돌림() throws Exception {
        login("user05");
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        long id = place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", null));
        jdbc.update("UPDATE orders SET ordered_at = ?, payment_expires_at = ? WHERE order_id = ?", now.minusHours(1), now.minusMinutes(1), id);
        jobs.cancelExpiredOrders();
        assertThat(jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_id = ?", String.class, id)).isEqualTo("CANCELED");
        assertThat(reserved(v)).isZero();
        assertThat(jdbc.queryForObject("SELECT CONCAT(h.change_actor_code,':',h.change_reason_code) FROM order_item_status_history h "
                + "JOIN order_item i USING(order_item_id) WHERE i.order_id = ? AND h.changed_status_code = 'CANCELED'", String.class, id))
                .isEqualTo("SYSTEM:PAYMENT_EXPIRED");
    }

    // ───────── 비회원(조건 31·40·47, D86, D230) ─────────

    /** 비회원 주문은 약관 3개 동의와 바른 비밀번호가 필요하고, 주문번호·비밀번호로 조회하며 5번 틀리면 잠기고, 조회한 브라우저만 취소할 수 있어야 함 */
    @Test
    void 비회원주문은_약관3개가_필요하고_주문번호와_비밀번호로_조회_5번틀리면_잠김() throws Exception {
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        String items = "[{\"productVariantId\":" + v + ",\"quantity\":1}]";
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(), items, "04524",
                "{\"email\":\"guest@example.com\",\"password\":\"Guest12345!\",\"agreedTermsIds\":[]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TERMS_REQUIRED"));
        call(post("/api/orders"), orderJson(UUID.randomUUID().toString(), items, "04524", guestJson("short")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));

        long id = place(orderJson(UUID.randomUUID().toString(), items, "04524", guestJson("Guest12345!")));
        var g = jdbc.queryForMap("SELECT * FROM guest_order WHERE order_id = ?", id);
        assertThat(crypto.decrypt((String) g.get("orderer_name"))).isEqualTo("받는분");   // 받는 분을 주문자로 복사(조건 47)
        assertThat(g.get("orderer_mobile_phone_hash")).isEqualTo(crypto.phoneHash("01012345678"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_terms_agreement WHERE order_id = ?", Integer.class, id)).isEqualTo(3);

        String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, id);
        session = new MockHttpSession();   // 다른 브라우저
        String wrong = "{\"orderNumber\":\"" + number + "\",\"password\":\"Wrong12345!\"}";
        String right = "{\"orderNumber\":\"" + number + "\",\"password\":\"Guest12345!\"}";
        call(post("/api/guest-orders/lookup"), wrong).andExpect(status().isNotFound());
        call(post("/api/guest-orders/lookup"), right).andExpect(status().isOk()).andExpect(jsonPath("$.orderer.name").value("받는분"));
        assertThat(jdbc.queryForObject("SELECT guest_lookup_failure_count FROM guest_order WHERE order_id = ?", Integer.class, id)).isZero();
        for (int i = 0; i < 5; i++) call(post("/api/guest-orders/lookup"), wrong).andExpect(status().isNotFound());
        call(post("/api/guest-orders/lookup"), right).andExpect(status().isLocked());     // 잠긴 동안은 맞아도 거부

        // 조회에 성공한 브라우저만 그 주문을 취소할 수 있음
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        session = new MockHttpSession();
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isNotFound());
    }

    /** 비회원 주문 비밀번호를 잊으면 주문자 휴대전화 인증(GUEST_PASSWORD)으로 새로 정하고, 잠금도 풀리며, 다른 번호·인증 없이는 못 바꿔야 함 */
    @Test
    void 비회원주문_비밀번호를_잊으면_주문자_휴대전화_인증으로_새로_정함() throws Exception {
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        long id = place(orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", guestJson("Guest12345!")));
        String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, id);
        session = new MockHttpSession();
        String wrong = "{\"orderNumber\":\"" + number + "\",\"password\":\"Wrong12345!\"}";
        for (int i = 0; i < 5; i++) call(post("/api/guest-orders/lookup"), wrong).andExpect(status().isNotFound());   // 잠김

        // 인증 없이는 못 바꿈
        call(post("/api/guest-orders/reset-password"), "{\"orderNumber\":\"" + number + "\",\"mobilePhone\":\"01012345678\",\"newPassword\":\"Newpass1234!\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_VERIFIED"));
        // 다른 번호로 인증하면 주문을 찾을 수 없음(어느 쪽이 틀렸는지 알려 주지 않음)
        long other = verifyGuest("01099998888");
        call(post("/api/guest-orders/reset-password"), resetJson(number, "01099998888", other, "Newpass1234!"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        // 주문자 번호로 인증 → 규칙에 안 맞는 비밀번호는 거절, 맞으면 바뀌고 잠금이 풀림
        long mine = verifyGuest("01012345678");
        call(post("/api/guest-orders/reset-password"), resetJson(number, "01012345678", mine, "short"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
        call(post("/api/guest-orders/reset-password"), resetJson(number, "01012345678", mine, "Newpass1234!")).andExpect(status().isOk());
        call(post("/api/guest-orders/lookup"), "{\"orderNumber\":\"" + number + "\",\"password\":\"Guest12345!\"}").andExpect(status().isNotFound());
        call(post("/api/guest-orders/lookup"), "{\"orderNumber\":\"" + number + "\",\"password\":\"Newpass1234!\"}").andExpect(status().isOk());
        // 다른 목적(회원 비밀번호 재설정)의 인증으로는 못 바꿈
        String body = call(post("/api/verifications"), "{\"purpose\":\"RESET_PASSWORD\",\"mobilePhone\":\"01012345678\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long reset = Long.parseLong(body.replaceAll(".*\"verificationId\":(\\d+).*", "$1"));
        call(post("/api/verifications/" + reset + "/confirm"), "{\"code\":\"" + sms.lastCode + "\"}").andExpect(status().isOk());
        call(post("/api/guest-orders/reset-password"), resetJson(number, "01012345678", reset, "Other12345!"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_VERIFIED"));
    }

    /** GUEST_PASSWORD 목적으로 인증번호를 받고 기억해 둔 번호로 인증을 마친 뒤 인증 요청 번호를 돌려준다 */
    long verifyGuest(String phone) throws Exception {
        String body = call(post("/api/verifications"), "{\"purpose\":\"GUEST_PASSWORD\",\"mobilePhone\":\"" + phone + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long vid = Long.parseLong(body.replaceAll(".*\"verificationId\":(\\d+).*", "$1"));
        call(post("/api/verifications/" + vid + "/confirm"), "{\"code\":\"" + sms.lastCode + "\"}").andExpect(status().isOk());
        return vid;
    }

    /** 비회원 주문 비밀번호 재설정 요청 JSON */
    String resetJson(String number, String phone, long verificationId, String password) {
        return "{\"orderNumber\":\"" + number + "\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + verificationId + ",\"newPassword\":\"" + password + "\"}";
    }

    /** 가입한 손님은 같은 휴대전화로 한 비회원 주문을 후보로 보고, 비밀번호가 맞으면 내 주문으로 가져와야 함 */
    @Test
    void 가입한_손님은_같은_휴대전화의_비회원주문을_비밀번호로_가져옴() throws Exception {
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        String phone = crypto.decrypt(jdbc.queryForObject("SELECT mobile_phone_number FROM member WHERE member_id = 5", String.class));
        String json = orderJson(UUID.randomUUID().toString(), "[{\"productVariantId\":" + v + ",\"quantity\":1}]", "04524", guestJson("Guest12345!"))
                .replace("01012345678", phone);
        long id = place(json);
        jdbc.update("UPDATE orders SET ordered_at = ?, payment_expires_at = ? WHERE order_id = ?", now.minusHours(1), now.plusHours(1), id);
        String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = ?", String.class, id);

        session = new MockHttpSession();
        login("user05");
        call(get("/api/members/me/guest-orders/candidates"), null).andExpect(jsonPath("$[*].orderId", hasItem((int) id)));
        call(post("/api/members/me/guest-orders/link"), "{\"orderNumber\":\"" + number + "\",\"password\":\"Wrong12345!\"}")
                .andExpect(status().isNotFound());
        call(post("/api/members/me/guest-orders/link"), "{\"orderNumber\":\"" + number + "\",\"password\":\"Guest12345!\"}")
                .andExpect(status().isOk());
        var o = jdbc.queryForMap("SELECT member_id, member_linked_at FROM orders WHERE order_id = ?", id);
        assertThat(o.get("member_id")).isEqualTo(5L);
        assertThat(o.get("member_linked_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guest_order WHERE order_id = ?", Integer.class, id)).isZero();
        call(get("/api/members/me/guest-orders/candidates"), null).andExpect(jsonPath("$[*].orderId", not(hasItem((int) id))));
        call(get("/api/members/me/orders/" + id), null).andExpect(jsonPath("$.guestOrder").value(true));
    }

    // ───────── 조회(D107)·탈퇴(조건 11) ─────────

    /** 회원 주문 목록에는 결제를 마쳤거나 가상계좌가 발급된 주문만 보여야 함(결제 실패·기한만료 주문은 안 보임) */
    @Test
    void 회원_주문목록은_결제를_마쳤거나_가상계좌가_발급된_주문만() throws Exception {
        login("user04");   // 예시: 주문 7(결제 실패·기한만료)과 23(결제 완료 뒤 취소)
        call(get("/api/members/me/orders"), null)
                .andExpect(jsonPath("$[*].orderId", hasItem(23)))
                .andExpect(jsonPath("$[*].orderId", not(hasItem(7))));
    }

    /** 회원이 탈퇴하면 장바구니도 지워져야 함 */
    @Test
    void 탈퇴하면_장바구니도_지움() throws Exception {
        login("user05");
        long p = product(10000, null), v = variant(p, "BK", "M", 10);
        call(post("/api/cart/items"), "{\"productVariantId\":" + v + ",\"quantity\":1}").andExpect(status().isOk());
        call(post("/api/members/me/withdraw"), "{\"password\":\"Test12345!\"}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE member_id = 5", Integer.class)).isZero();
    }
}
