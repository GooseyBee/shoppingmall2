package com.shoppingmall.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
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
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.Line;
import com.shoppingmall.payment.FakeGateway;

/**
 * 분리보관·파기 시험(5-6). 자동 작업은 바로 부르고, 시간이 지난 것은 이력 일시를 옮겨 만든다.
 * 개발 DB에서 돌지만 @Transactional이라 끝나면 모두 되돌린다. 주문이 없는 예시 회원 user15를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PrivacyFlowTest {

    @TestConfiguration
    static class FakeConfig {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    static final String ERASED = "(개인정보 파기)", GUEST_PW = "Guest12345!";
    static final long MEMBER = 15;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired FakeGateway toss;
    @Autowired CryptoService crypto;
    @Autowired DeliveryService delivery;
    @Autowired OrderPrivacyService privacy;
    @Autowired PrivacyJobs jobs;
    @Autowired com.shoppingmall.delivery.service.ReturnService returns;
    @Autowired jakarta.persistence.EntityManager em;   // 시험 전체가 한 트랜잭션이라, 회원 표를 SQL로 확인하기 전에 flush

    MockHttpSession session = new MockHttpSession();
    long variant;

    @BeforeEach
    void setUp() {
        toss.reset();
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, "
                + "manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?, '보관시험', 'ON_SALE', NOW() - INTERVAL 1 DAY, "
                + "'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZP" + System.nanoTime() % 1_000_000);
        long pid = lastId();
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) "
                + "VALUES (?, NOW() - INTERVAL 1 DAY, 30000, 'NONE')", pid);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) "
                + "VALUES (?, 'BK', 'M', ?, 100)", pid, "ZPV" + pid);
        variant = lastId();
    }

    // ───────── 준비 ─────────

    long lastId() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    void login() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user15\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    void withdraw() throws Exception {
        call(post("/api/members/me/withdraw"), "{\"password\":\"Test12345!\"}").andExpect(status().isOk());
        em.flush();
    }

    long order(String method, boolean guest) throws Exception {
        String g = "";
        if (guest) {
            List<Long> terms = jdbc.queryForList("SELECT t.terms_id FROM terms t WHERE t.terms_type_code IN ('USE','GUEST_PRIVACY','AGE14') "
                    + "AND t.effective_at <= NOW() AND NOT EXISTS (SELECT 1 FROM terms t2 WHERE t2.terms_type_code = t.terms_type_code "
                    + "AND t2.effective_at <= NOW() AND t2.effective_at > t.effective_at)", Long.class);
            g = ",\"guest\":{\"email\":\"guest@example.com\",\"password\":\"" + GUEST_PW + "\",\"agreedTermsIds\":" + terms + "}";
        }
        String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\""
                + method + "\",\"items\":[{\"productVariantId\":" + variant + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\","
                + "\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\",\"deliveryMessage\":\"문 앞\"}" + g + "}";
        return ((Number) JsonPath.read(call(post("/api/orders"), json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.orderId")).longValue();
    }

    long paid(String method, boolean guest) throws Exception {
        long id = order(method, guest);
        toss.confirmMode = method.equals("CARD") ? FakeGateway.Mode.CARD : FakeGateway.Mode.VIRTUAL_ACCOUNT;
        String started = call(post("/api/orders/" + id + "/payments"), "{\"paymentMethod\":\"" + method + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String key = "pk_" + UUID.randomUUID();
        call(post("/api/payments/confirm"), "{\"paymentKey\":\"" + key + "\",\"orderId\":\"" + JsonPath.read(started, "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(started, "$.amount") + "}").andExpect(status().isOk());
        if (method.equals("VIRTUAL_ACCOUNT")) {
            toss.deposit(key);
            call(post("/api/orders/" + id + "/payments/refresh"), null).andExpect(status().isOk());
        }
        return id;
    }

    long item(long orderId) {
        return jdbc.queryForObject("SELECT MIN(order_item_id) FROM order_item WHERE order_id = ?", Long.class, orderId);
    }

    long deliver(long orderId) {
        long d = delivery.print(orderId, 1, String.valueOf(800_000_000_000L + orderId), List.of(new Line(item(orderId), 1)), 3L);
        delivery.handOver(d, 3L);
        delivery.complete(d, null, "경비실 김경비", 3L);
        return d;
    }

    void confirm(long orderId) throws Exception {
        call(post("/api/orders/" + orderId + "/items/" + item(orderId) + "/confirm"), null).andExpect(status().isOk());
    }

    Map<String, Object> row(String sql, Object... args) {
        return jdbc.queryForMap(sql, args);
    }

    int count(String table, long orderId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE order_id = ?", Integer.class, orderId);
    }

    boolean removed(long orderId) {
        return row("SELECT personal_data_removed_at r FROM orders WHERE order_id = ?", orderId).get("r") != null;
    }

    /** 그 주문의 모든 일(이력·수납·취소)을 옛날로 옮김 */
    void age(long orderId, String interval) {
        jdbc.update("UPDATE orders SET ordered_at = ordered_at - INTERVAL " + interval + ", payment_expires_at = payment_expires_at - INTERVAL "
                + interval + " WHERE order_id = ?", orderId);
        jdbc.update("UPDATE order_item_status_history SET status_changed_at = status_changed_at - INTERVAL " + interval
                + " WHERE order_item_id IN (SELECT order_item_id FROM order_item WHERE order_id = ?)", orderId);
        jdbc.update("UPDATE payment_collection SET created_at = created_at - INTERVAL " + interval + ", collection_completed_at = collection_completed_at - INTERVAL " + interval
                + ", collection_canceled_at = collection_canceled_at - INTERVAL " + interval + " WHERE order_id = ?", orderId);
    }

    // ───────── 탈퇴 ─────────

    @Test
    void 끝난_주문만_있으면_탈퇴할때_바로_옮기고_비움_금액은_남음() throws Exception {
        login();
        var before = row("SELECT member_name, mobile_phone_number, mobile_phone_hash, email FROM member WHERE member_id = ?", MEMBER);
        long id = paid("VIRTUAL_ACCOUNT", false);
        long d = deliver(id);
        confirm(id);
        jdbc.update("INSERT INTO order_memo (order_id, memo_writer_id, memo_content) VALUES (?, 3, '김손님이 전화함')", id);

        withdraw();

        var a = row("SELECT * FROM order_archive WHERE order_id = ?", id);
        assertThat(a.get("archive_reason_code")).isEqualTo("WITHDRAWN");
        assertThat(a.get("retention_until_date").toString()).isEqualTo(LocalDate.now().plusYears(5).toString());
        // 회원을 저장할 때마다 새 암호문이 되므로 풀어서 비교
        for (var c : Map.of("orderer_name", "member_name", "orderer_mobile_phone_number", "mobile_phone_number", "orderer_email", "email").entrySet())
            assertThat(crypto.decrypt((String) a.get(c.getKey()))).as(c.getKey()).isEqualTo(crypto.decrypt((String) before.get(c.getValue())));
        assertThat(a.get("orderer_mobile_phone_hash")).isEqualTo(before.get("mobile_phone_hash"));
        assertThat(crypto.decrypt((String) a.get("recipient_name"))).isEqualTo("받는분");
        var pa = row("SELECT pa.* FROM payment_archive pa JOIN payment p USING (payment_id) JOIN payment_collection c USING (payment_collection_id) "
                + "WHERE c.order_id = ?", id);
        assertThat(crypto.decrypt((String) pa.get("virtual_account_number"))).isEqualTo("X1234567890123");
        assertThat(pa.get("retention_until_date")).isEqualTo(a.get("retention_until_date"));
        var da = row("SELECT * FROM delivery_archive WHERE delivery_id = ?", d);
        assertThat(crypto.decrypt((String) da.get("base_address"))).isEqualTo("서울 중구 세종대로 1");

        assertErased(id);
        assertThat(row("SELECT receive_place FROM delivery WHERE delivery_id = ?", d).get("receive_place")).isNull();   // ★4
        assertThat(row("SELECT memo_content FROM order_memo WHERE order_id = ?", id).get("memo_content")).isEqualTo(ERASED);
        assertThat(row("SELECT expected_payment_amount a FROM orders WHERE order_id = ?", id).get("a")).isNotEqualTo(0);
        assertThat(count("order_item", id)).isEqualTo(1);
        assertThat(count("order_archive", id)).isEqualTo(1);

        var m = row("SELECT * FROM member WHERE member_id = ?", MEMBER);
        assertThat(m.get("personal_data_removed_at")).isNotNull();
        assertThat(m.get("member_name")).isNull();
        assertThat(m.get("mobile_phone_hash")).isNull();       // 같은 번호로 다시 가입할 수 있음
        assertThat(m.get("withdrawn_phone_hash")).isNotNull();
    }

    @Test
    void 진행중_주문이_있으면_아무것도_옮기지_않고_마지막_주문이_끝나면_모두_옮김_미결제는_옮기지_않고_비움() throws Exception {
        login();
        long done = paid("CARD", false), going = paid("CARD", false), unpaid = order("CARD", false);
        deliver(done);
        confirm(done);
        call(post("/api/orders/" + unpaid + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());

        withdraw();
        jobs.archiveFinished();
        em.flush();
        assertThat(removed(done)).isFalse();
        assertThat(row("SELECT mobile_phone_hash h FROM member WHERE member_id = ?", MEMBER).get("h")).isNotNull();
        // 원문과 IP는 탈퇴할 때 바로 비움(결제 조건 124·238)
        for (long id : List.of(done, going)) assertNoTraces(id);

        deliver(going);   // 배송완료만으로는 끝이 아님
        jobs.archiveFinished();
        assertThat(removed(going)).isFalse();
        long it = item(going);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CONFIRMED' WHERE order_item_id = ?", it);
        jobs.archiveFinished();
        em.flush();

        for (long id : List.of(done, going, unpaid)) assertErased(id);
        assertThat(count("order_archive", done) + count("order_archive", going)).isEqualTo(2);
        assertThat(count("order_archive", unpaid)).isZero();   // 조건 79
        assertThat(row("SELECT member_name n FROM member WHERE member_id = ?", MEMBER).get("n")).isNull();
    }

    @Test
    void 이름없는_회원은_받는분_이름으로_보관() throws Exception {
        login();
        long id = paid("CARD", false);
        deliver(id);
        confirm(id);
        jdbc.update("UPDATE member SET member_name = NULL WHERE member_id = ?", MEMBER);
        privacy.archive(id, "WITHDRAWN");
        assertThat(crypto.decrypt((String) row("SELECT orderer_name n FROM order_archive WHERE order_id = ?", id).get("n"))).isEqualTo("받는분");
    }

    // ───────── 옮긴 뒤 불량 반품(조건 280, D315) ─────────

    @Test
    void 옮긴_주문의_불량_반품은_관리자가_받고_끝나면_다시_비우고_기한을_늘림() throws Exception {
        login();
        long id = paid("CARD", false);
        deliver(id);
        confirm(id);
        withdraw();
        assertThat(removed(id)).isTrue();
        // 한 달 전에 끝나 옮긴 것으로
        jdbc.update("UPDATE order_archive SET archived_at = archived_at - INTERVAL 1 MONTH, retention_until_date = retention_until_date - INTERVAL 1 MONTH WHERE order_id = ?", id);
        jdbc.update("UPDATE delivery_archive SET archived_at = archived_at - INTERVAL 1 MONTH, retention_until_date = retention_until_date - INTERVAL 1 MONTH "
                + "WHERE delivery_id IN (SELECT delivery_id FROM delivery WHERE order_id = ?)", id);
        assertThat((Map<?, ?>) returns.options(id).get("pickup")).isEmpty();   // 회수지는 새로 물음

        long rid = returns.request(id, new com.shoppingmall.delivery.service.ReturnService.Request("RETURN", "DEFECT", "김손님: 솔기가 터짐",
                List.of(new com.shoppingmall.delivery.service.ReturnService.Line(item(id), 1, null)),
                new com.shoppingmall.delivery.service.ReturnService.Pickup("새이름", "01099998888", null, "04524", "서울 중구 새주소 2", null),
                List.of("https://img.example.com/d.jpg")), "ADMIN", 3L);
        returns.accept(rid, 1, "900000000001", 3L);
        jobs.archiveFinished();   // 진행 중에는 비우지 않음
        assertThat(row("SELECT pickup_base_address a FROM return_request WHERE return_request_id = ?", rid).get("a")).isNotNull();
        returns.arrived(rid, null, 3L);
        returns.inspect(rid, List.of(new com.shoppingmall.delivery.service.ReturnService.Inspect(item(id), "PASS", null, null)), 3L);
        returns.complete(rid, null, null, null, 3L);
        assertThat(privacy.endedAt(id)).isNotNull();
        jobs.archiveFinished();

        assertErased(id);
        String until = LocalDate.now().plusYears(5).toString();
        assertThat(row("SELECT retention_until_date d FROM order_archive WHERE order_id = ?", id).get("d").toString()).isEqualTo(until);
        var da = jdbc.queryForList("SELECT a.* FROM delivery_archive a JOIN delivery d USING (delivery_id) WHERE d.order_id = ? ORDER BY a.delivery_id", id);
        assertThat(da).hasSize(2).allSatisfy(x -> assertThat(x.get("retention_until_date").toString()).isEqualTo(until));
        assertThat(crypto.decrypt((String) da.get(1).get("base_address"))).isEqualTo("서울 중구 새주소 2");   // 회수 송장의 주소도 보관으로
    }

    // ───────── 주문이 끝난 날(조건 227, ★1) ─────────

    @Test
    void 환불이_끝나지_않았으면_기다림() throws Exception {
        login();
        long id = paid("VIRTUAL_ACCOUNT", false);
        call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\",\"refundAccount\":{\"bankCode\":\"88\","
                + "\"accountNumber\":\"110123456789\",\"holderName\":\"김손님\"}}").andExpect(status().isOk());
        assertThat(privacy.endedAt(id)).isNull();   // 가상계좌 환불 처리중(PENDING)이면 환불도 처리중이라 기다림(결제 조건 271, D287)

        String cancels = " WHERE payment_id IN (SELECT payment_id FROM payment p JOIN payment_collection c USING (payment_collection_id) WHERE c.order_id = ?)";
        jdbc.update("UPDATE payment_cancel SET virtual_account_refund_status_code = 'FAILED'" + cancels, id);
        assertThat(privacy.endedAt(id)).isNull();
        jdbc.update("UPDATE payment_cancel SET virtual_account_refund_status_code = 'COMPLETED'" + cancels, id);
        jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = NOW() WHERE order_id = ?", id);
        assertThat(privacy.endedAt(id)).isNotNull();
        jdbc.update("UPDATE refund SET refund_status_code = 'FAILED', refund_completed_at = NULL WHERE order_id = ?", id);
        assertThat(privacy.endedAt(id)).isNull();
    }

    @Test
    void 취소한_뒤_늦게_들어온_돈이_남아_있으면_기다림() throws Exception {
        login();
        long id = paid("VIRTUAL_ACCOUNT", false);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED' WHERE order_id = ?", id);
        assertThat(privacy.endedAt(id)).isNull();
    }

    /** 설계 예시의 보존기한과 계산한 끝난 날을 맞춰 봄. 8·13번은 구매확정 뒤 반품 거절이 있어 조건 227과 다름(설계에_알릴것 35) */
    @Test
    void 예시_주문의_끝난날은_보존기한과_맞음_반품중이거나_환불실패면_끝나지_않음() {
        for (var a : jdbc.queryForList("SELECT order_id, retention_until_date d FROM order_archive WHERE order_id NOT IN (8, 13)")) {
            long id = ((Number) a.get("order_id")).longValue();
            assertThat(privacy.endedAt(id).toLocalDate().plusYears(5).toString()).as("주문 " + id).isEqualTo(a.get("d").toString());
        }
        assertThat(privacy.endedAt(8)).isEqualTo(LocalDateTime.parse("2026-10-20T11:00:00"));
        assertThat(privacy.endedAt(13)).isEqualTo(LocalDateTime.parse("2026-09-26T10:00:00"));
        for (long id : new long[]{1, 2, 11, 25, 27}) assertThat(privacy.endedAt(id)).as("주문 " + id).isNull();
    }

    @Test
    void 예시_주문을_모두_비워도_DB제약에_걸리지_않고_개인정보가_남지_않음() {
        for (long id : jdbc.queryForList("SELECT order_id FROM orders WHERE order_id <= 35", Long.class)) {
            privacy.erase(id);
            assertErased(id);
        }
    }

    // ───────── 비회원 동의 철회(★3) ─────────

    @Test
    void 비회원_철회는_진행중이면_끝날때까지_조회되고_끝나면_옮겨져_조회할수_없음() throws Exception {
        long id = paid("CARD", true);
        String number = (String) row("SELECT order_number n FROM orders WHERE order_id = ?", id).get("n");
        String right = "{\"orderNumber\":\"" + number + "\",\"password\":\"" + GUEST_PW + "\"}";
        call(post("/api/guest-orders/revoke-consent"), right.replace(GUEST_PW, "Wrong12345!")).andExpect(status().isNotFound());
        call(post("/api/guest-orders/revoke-consent"), right).andExpect(status().isOk()).andExpect(jsonPath("$.archived").value(false));
        call(post("/api/guest-orders/revoke-consent"), right).andExpect(jsonPath("$.code").value("ALREADY_REVOKED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_terms_agreement WHERE order_id = ? AND revoked_at IS NOT NULL",
                Integer.class, id)).isEqualTo(1);   // 비회원 개인정보 동의 하나만
        assertNoTraces(id);
        call(post("/api/guest-orders/lookup"), right).andExpect(status().isOk());

        // 회원이 가져올 수 없음
        MockHttpSession guest = session;
        session = new MockHttpSession();
        login();
        jdbc.update("UPDATE member SET mobile_phone_hash = ? WHERE member_id = ?", crypto.phoneHash("01012345678"), MEMBER);
        call(get("/api/members/me/guest-orders/candidates"), null).andExpect(jsonPath("$[*].orderId", not(hasItem((int) id))));
        call(post("/api/members/me/guest-orders/link"), right).andExpect(jsonPath("$.code").value("CONSENT_REVOKED"));
        session = guest;

        deliver(id);
        confirm(id);
        jobs.archiveFinished();
        var a = row("SELECT * FROM order_archive WHERE order_id = ?", id);
        assertThat(a.get("archive_reason_code")).isEqualTo("CONSENT_REVOKED");
        assertThat(crypto.decrypt((String) a.get("orderer_email"))).isEqualTo("guest@example.com");
        assertErased(id);
        call(post("/api/guest-orders/lookup"), right).andExpect(status().isNotFound());
        call(post("/api/orders/" + id + "/items/" + item(id) + "/confirm"), null).andExpect(status().isNotFound());   // 조회했던 브라우저도
    }

    // ───────── 기한 뒤 파기(조건 53·54, ★2) ─────────

    @Test
    void 미결제_취소는_직접_취소했어도_30일_뒤에_비움() throws Exception {
        login();
        long old = order("CARD", false), recent = order("CARD", false);
        for (long id : List.of(old, recent))
            call(post("/api/orders/" + id + "/cancel"), "{\"reasonCode\":\"ETC\",\"reasonContent\":\"김손님 사정\"}").andExpect(status().isOk());
        age(old, "30 DAY");
        age(recent, "29 DAY");
        jobs.eraseOverdue();
        assertErased(old);
        assertThat(count("order_archive", old)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item_status_history WHERE order_item_id = ? AND change_reason_content = ?",
                Integer.class, item(old), ERASED)).isEqualTo(1);
        assertThat(removed(recent)).isFalse();
    }

    @Test
    void 끝난_주문은_5년이_지나면_비우고_그때_탈퇴하면_옮기지_않음() throws Exception {
        login();
        long over = paid("CARD", false), under = paid("CARD", false), withdrawnLate = paid("CARD", false);
        for (long id : List.of(over, under, withdrawnLate)) {
            deliver(id);
            confirm(id);
        }
        // 5년 1일 전에 끝남 / 5년이 되려면 하루 남음
        age(over, "'5 1' YEAR_MONTH");
        age(under, "1825 DAY");
        age(withdrawnLate, "'6 0' YEAR_MONTH");
        privacy.archive(withdrawnLate, "WITHDRAWN");
        assertErased(withdrawnLate);
        assertThat(count("order_archive", withdrawnLate)).isZero();   // 조건 79
        jobs.eraseOverdue();
        assertErased(over);
        assertThat(removed(under)).isFalse();
    }

    @Test
    void 보관_기한_다음날부터_보관줄_3종을_지움() throws Exception {
        login();
        long over = paid("VIRTUAL_ACCOUNT", false), today = paid("VIRTUAL_ACCOUNT", false);
        for (long id : List.of(over, today)) {
            deliver(id);
            confirm(id);
            privacy.archive(id, "WITHDRAWN");
        }
        for (long id : List.of(over, today)) {
            LocalDate until = LocalDate.now().minusDays(id == over ? 1 : 0);
            for (String t : List.of("order_archive", "payment_archive", "delivery_archive")) {
                String key = t.equals("order_archive") ? "order_id = ?" : t.equals("delivery_archive")
                        ? "delivery_id IN (SELECT delivery_id FROM delivery WHERE order_id = ?)"
                        : "payment_id IN (SELECT payment_id FROM payment p JOIN payment_collection c USING (payment_collection_id) WHERE c.order_id = ?)";
                assertThat(jdbc.update("UPDATE " + t + " SET archived_at = archived_at - INTERVAL 1 YEAR, retention_until_date = ? WHERE " + key,
                        until, id)).as(t).isEqualTo(1);
            }
        }
        jobs.eraseOverdue();
        assertThat(count("order_archive", over)).isZero();
        assertThat(count("order_archive", today)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_archive JOIN delivery USING (delivery_id) WHERE order_id IN (?,?)",
                Integer.class, over, today)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_archive JOIN payment USING (payment_id) JOIN payment_collection "
                + "USING (payment_collection_id) WHERE order_id IN (?,?)", Integer.class, over, today)).isEqualTo(1);
    }

    // ───────── 확인 ─────────

    static final String PAY = "SELECT COUNT(*) FROM %s x JOIN payment p ON p.payment_id = x.payment_id "
            + "JOIN payment_collection c ON c.payment_collection_id = p.payment_collection_id WHERE c.order_id = ? AND (%s)";

    void none(String what, String sql, long orderId) {
        assertThat(jdbc.queryForObject(sql, Integer.class, orderId)).as(what + " 주문 " + orderId).isZero();
    }

    void assertNoTraces(long id) {
        none("IP", PAY.formatted("payment", "x.payment_ip_address IS NOT NULL"), id);
        none("요청 원문", PAY.formatted("payment_provider_request", "x.provider_request_raw_text IS NOT NULL OR x.provider_response_raw_text IS NOT NULL"), id);
        none("통지 원문", PAY.formatted("payment_provider_notification", "x.notification_raw_text IS NOT NULL"), id);
    }

    String left(String column) {
        return "(x." + column + " IS NOT NULL AND x." + column + " <> '" + ERASED + "')";
    }

    void assertErased(long id) {
        assertThat(removed(id)).as("제거일시 주문 " + id).isTrue();
        assertThat(count("guest_order", id)).isZero();
        assertThat(count("order_address", id)).isZero();
        assertNoTraces(id);
        none("가상계좌", PAY.formatted("payment_virtual_account", "x.virtual_account_number IS NOT NULL OR x.depositor_name IS NOT NULL"), id);
        none("카드번호", PAY.formatted("payment_card", "x.masked_card_number REGEXP '[0-9]' OR x.masked_card_number NOT LIKE '%%*%%'"), id);
        none("발급번호", PAY.formatted("cash_receipt", "x.masked_issue_number REGEXP '[0-9]' OR " + left("issue_failure_content")), id);
        none("결제 실패", PAY.formatted("payment", left("payment_failure_content")), id);
        none("취소 글", PAY.formatted("payment_cancel", left("cancel_reason_content") + " OR " + left("cancel_failure_content")), id);
        none("보류 글", PAY.formatted("payment_hold", left("hold_reason_content") + " OR " + left("release_reason_content")), id);
        none("통지 글", PAY.formatted("payment_provider_notification", left("process_failure_content")), id);
        none("배송", "SELECT COUNT(*) FROM delivery WHERE order_id = ? AND COALESCE(recipient_name, recipient_mobile_phone_number, "
                + "recipient_phone_number, postal_code, base_address, detail_address, delivery_message, receive_place) IS NOT NULL", id);
        none("회수지·반품 사유", "SELECT COUNT(*) FROM return_request x WHERE x.order_id = ? AND (COALESCE(pickup_recipient_name, "
                + "pickup_recipient_mobile_phone_number, pickup_recipient_phone_number, pickup_postal_code, pickup_base_address, "
                + "pickup_detail_address) IS NOT NULL OR " + left("return_reason_content") + ")", id);
        none("반품 사진", "SELECT COUNT(*) FROM return_image JOIN return_request USING (return_request_id) WHERE order_id = ?", id);
        none("검수 글", "SELECT COUNT(*) FROM return_item x JOIN return_request r USING (return_request_id) WHERE r.order_id = ? AND "
                + left("inspection_reject_reason_content"), id);
        none("반품 이력 글", "SELECT COUNT(*) FROM return_request_status_history x JOIN return_request r USING (return_request_id) "
                + "WHERE r.order_id = ? AND " + left("change_reason_content"), id);
        none("상태 이력 글", "SELECT COUNT(*) FROM order_item_status_history x JOIN order_item i USING (order_item_id) WHERE i.order_id = ? AND "
                + left("change_reason_content"), id);
        none("메모", "SELECT COUNT(*) FROM order_memo x WHERE x.order_id = ? AND " + left("memo_content"), id);
        none("배송 문제 글", "SELECT COUNT(*) FROM delivery_issue x JOIN delivery d USING (delivery_id) WHERE d.order_id = ? AND ("
                + left("handling_content") + " OR " + left("carrier_check_content") + ")", id);
        none("에스크로 글", "SELECT COUNT(*) FROM escrow_delivery x JOIN delivery d USING (delivery_id) WHERE d.order_id = ? AND "
                + left("request_failure_content"), id);
    }
}
