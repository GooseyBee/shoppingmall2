package com.shoppingmall.member;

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
 * 고객 활동 시험: 좋아요(다시 누르면 취소)·위시리스트·재입고 알림(품절만, 입고되면 알림일시).
 * @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ActivityFlowTest {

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

    /** 손님 user05로 로그인함 */
    void login() throws Exception {
        as(customer, post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
    }

    /** 좋아요는 로그인해야 되고 다시 누르면 취소되며, 위시리스트는 두 번 담아도 한 줄이고 판매하지 않는 상품은 못 담아야 함 */
    @Test
    void likeAndWishlist() throws Exception {
        long v = variant(30000, 5);
        long p = jdbc.queryForObject("SELECT product_id FROM product_variant WHERE product_variant_id = ?", Long.class, v);
        as(customer, post("/api/members/me/likes/" + p), null).andExpect(status().isUnauthorized());
        as(customer, get("/api/products/" + p + "/my"), null).andExpect(jsonPath("$.likeCount").value(0)).andExpect(jsonPath("$.liked").value(false));
        login();
        as(customer, post("/api/members/me/likes/" + p), null).andExpect(jsonPath("$.liked").value(true)).andExpect(jsonPath("$.likeCount").value(1));
        as(customer, post("/api/members/me/likes/" + p), null).andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.likeCount").value(0));
        as(customer, put("/api/members/me/wishlist/" + p), null).andExpect(jsonPath("$.wished").value(true));
        as(customer, put("/api/members/me/wishlist/" + p), null).andExpect(jsonPath("$.wished").value(true));   // 두 번 담아도 한 줄
        as(customer, get("/api/members/me/wishlist"), null).andExpect(jsonPath("$[0].product_id").value(p)).andExpect(jsonPath("$[0].price.salePrice").value(30000));
        as(customer, delete("/api/members/me/wishlist/" + p), null).andExpect(jsonPath("$.wished").value(false));
        jdbc.update("UPDATE product SET sale_status_code = 'READY', sale_start_at = NULL WHERE product_id = ?", p);
        as(customer, put("/api/members/me/wishlist/" + p), null).andExpect(status().isNotFound());
    }

    /** 재입고 알림은 품절 단품만 신청되고(재고 있으면 IN_STOCK) 중복 없이 하나이며, 취소 뒤 다시 신청할 수 있고 입고되면 알림일시가 채워져야 함 */
    @Test
    void restockAlert() throws Exception {
        admin("act" + System.nanoTime() % 100000, 1);
        long v = variant(30000, 0), inStock = variant(30000, 3);
        login();
        as(customer, post("/api/members/me/restock-alerts"), "{\"productVariantId\":" + inStock + "}").andExpect(jsonPath("$.code").value("IN_STOCK"));
        as(customer, post("/api/members/me/restock-alerts"), "{\"productVariantId\":" + v + "}").andExpect(jsonPath("$.waitingVariantIds[0]").value(v));
        as(customer, post("/api/members/me/restock-alerts"), "{\"productVariantId\":" + v + "}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restock_alert WHERE product_variant_id = ?", Integer.class, v)).isEqualTo(1);
        long alertId = jdbc.queryForObject("SELECT restock_alert_id FROM restock_alert WHERE product_variant_id = ?", Long.class, v);
        // 취소하고 다시 신청: 기다리는 것은 하나
        as(customer, post("/api/members/me/restock-alerts/" + alertId + "/cancel"), null).andExpect(status().isOk());
        as(customer, post("/api/members/me/restock-alerts/" + alertId + "/cancel"), null).andExpect(status().isNotFound());
        as(customer, post("/api/members/me/restock-alerts"), "{\"productVariantId\":" + v + "}").andExpect(status().isOk());
        // 입고하면 알림일시
        adm(post("/api/admin/product-variants/" + v + "/stock-changes"), "{\"type\":\"IN\",\"quantity\":2}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restock_alert WHERE product_variant_id = ? AND notified_at IS NOT NULL", Integer.class, v)).isEqualTo(1);
        as(customer, get("/api/members/me/restock-alerts"), null).andExpect(jsonPath("$[?(@.product_variant_id == " + v + ")].notified_at").isNotEmpty());
        as(customer, get("/api/products/" + jdbc.queryForObject("SELECT product_id FROM product_variant WHERE product_variant_id = ?", Long.class, v) + "/my"), null)
                .andExpect(jsonPath("$.waitingVariantIds").isEmpty());
    }
}
