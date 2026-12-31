package com.shoppingmall.stats;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

/** 관리자 통계(◆): 숫자가 맞게 묶이는지, 기간 검사, 메뉴 보기 권한. @Transactional이라 끝나면 되돌린다 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StatsFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    MockHttpSession admin;

    /** role: 1 전체 관리, 2 상품(상품·전시·재고) */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        admin = new MockHttpSession();
        call(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(call(get("/api/admin/auth/two-factor/setup"), null).andReturn().getResponse().getContentAsString(), "$.secret");
        call(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 관리자 세션으로 요청을 보내고(JSON이 있으면 본문에 담음), 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** SQL로 숫자 하나(개수·합계)를 세어 돌려주는 도우미 */
    long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    /** 매출은 승인 금액에서 환불 금액을 뺀 값이어야 하고, 일·월·주 단위 칸이 빈칸 없이 채워져야 함. 상품·반품 통계도 열려야 함 */
    @Test
    void 매출은_승인금액에서_돌려준금액을_빼고_기간칸을_빈칸없이_채운다() throws Exception {
        admin("stat01", 1);
        String from = "2026-11-01", to = "2026-11-30";
        long paid = count("SELECT COALESCE(SUM(approved_payment_amount), 0) FROM payment WHERE payment_approved_at >= ? AND payment_approved_at < ?", from, "2026-12-01");
        long refunded = count("SELECT COALESCE(SUM(cancel_amount), 0) FROM payment_cancel WHERE cancel_status_code = 'DONE' AND cancel_completed_at >= ? AND cancel_completed_at < ?", from, "2026-12-01");
        call(get("/api/admin/stats/sales?from=" + from + "&to=" + to + "&unit=DAY"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.paid").value(paid))
                .andExpect(jsonPath("$.refunded").value(refunded))
                .andExpect(jsonPath("$.net").value(paid - refunded))
                .andExpect(jsonPath("$.series.length()").value(30))
                .andExpect(jsonPath("$.series[0].period").value("2026-11-01"));
        call(get("/api/admin/stats/sales?from=2026-01-01&to=2026-12-31&unit=MONTH"), null)
                .andExpect(jsonPath("$.series.length()").value(12)).andExpect(jsonPath("$.series[10].period").value("2026-11"));
        // 주 묶음은 월요일 시작(2026-11-01은 일요일 → 10-26 주)
        call(get("/api/admin/stats/members?from=" + from + "&to=" + to + "&unit=WEEK"), null)
                .andExpect(jsonPath("$.series[0].period").value("2026-10-26"));
        call(get("/api/admin/stats/products?from=2020-01-01&to=2026-12-31"), null).andExpect(status().isOk());
        call(get("/api/admin/stats/returns?from=2020-01-01&to=2026-12-31"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.requests").value(count("SELECT COUNT(*) FROM return_request WHERE return_request_status_code <> 'REVOKED'")));
    }

    /** 적립금으로 모두 내서 결제 승인이 없는 주문도 주문 수와 결제된 주문 수에 1씩 더해져야 함 */
    @Test
    void 적립금으로만_낸_주문도_결제된_주문으로_센다() throws Exception {
        admin("stat04", 1);
        // 결제 승인이 없는 주문 하나를 골라 낼 돈을 0원으로(적립금으로 모두 낸 주문의 모양)
        var o = jdbc.queryForMap("SELECT o.order_id, DATE(o.ordered_at) AS d FROM orders o WHERE o.expected_payment_amount > 0 AND o.member_id IS NOT NULL AND o.delivery_fee_amount + o.extra_delivery_fee_amount = 0 AND NOT EXISTS (SELECT 1 FROM payment_collection pc "
                + "JOIN payment p ON p.payment_collection_id = pc.payment_collection_id WHERE pc.order_id = o.order_id AND p.payment_approved_at IS NOT NULL) ORDER BY o.order_id LIMIT 1");
        String q = "?from=" + o.get("d") + "&to=" + o.get("d");
        int before = JsonPath.read(call(get("/api/admin/stats/orders" + q + "&unit=DAY"), null).andReturn().getResponse().getContentAsString(), "$.orders");
        jdbc.update("UPDATE orders SET used_point_amount = used_point_amount + expected_payment_amount, expected_payment_amount = 0, payment_expires_at = NULL WHERE order_id = ?", o.get("order_id"));
        call(get("/api/admin/stats/orders" + q + "&unit=DAY"), null).andExpect(jsonPath("$.orders").value(before + 1));
        call(get("/api/admin/stats/returns" + q), null).andExpect(jsonPath("$.paidOrders").value(before + 1));
    }

    /** 시작일이 끝일보다 늦거나, 일별로 1년을 넘거나, 없는 단위(YEAR)를 주면 400으로 막아야 함 */
    @Test
    void 기간이_뒤집히거나_일별로_1년을_넘으면_막는다() throws Exception {
        admin("stat02", 1);
        call(get("/api/admin/stats/orders?from=2026-12-01&to=2026-11-01"), null).andExpect(status().isBadRequest());
        call(get("/api/admin/stats/orders?from=2024-01-01&to=2026-12-01&unit=DAY"), null).andExpect(status().isBadRequest());
        call(get("/api/admin/stats/orders?from=2026-01-01&to=2026-02-01&unit=YEAR"), null).andExpect(status().isBadRequest());
    }

    @Test
    void 상세_통계는_메뉴에_맞는_집계만_허용한다() throws Exception {
        admin("stat05", 1);
        String q = "?from=2026-11-01&to=2026-11-30&report=";
        for (String view : "products category options canceled maker weekday hour channel source zone buyer".split(" ")) {
            call(get("/api/admin/stats/detail/orders" + q + view), null)
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        }
        for (String view : "cart cartOptions wishlist likes".split(" ")) {
            call(get("/api/admin/stats/detail/interest" + q + view), null)
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        }
        for (String view : "grade points".split(" ")) {
            call(get("/api/admin/stats/detail/members" + q + view), null)
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        }
        call(get("/api/admin/stats/detail/claims?from=2026-11-01&to=2026-11-30"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        call(get("/api/admin/stats/detail/orders" + q + "points"), null).andExpect(status().isBadRequest());
    }

    /** 상품 관리자(역할 2)처럼 그 통계 메뉴의 보기 권한이 없으면 403으로 못 봐야 함 */
    @Test
    void 그_메뉴의_보기_권한이_없으면_못_본다() throws Exception {
        admin("stat03", 2);
        call(get("/api/admin/stats/sales?from=2026-11-01&to=2026-11-30"), null).andExpect(status().isForbidden());
        call(get("/api/admin/stats/members?from=2026-11-01&to=2026-11-30"), null).andExpect(status().isForbidden());
    }
}
