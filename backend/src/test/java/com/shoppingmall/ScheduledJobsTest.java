package com.shoppingmall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.member.service.WithdrawnPhoneHashCleaner;
import com.shoppingmall.order.service.OrderJobs;
import com.shoppingmall.payment.FakeGateway;
import com.shoppingmall.payment.service.PaymentJobs;

/**
 * 정해진 시각에 저절로 도는 일 중 시험이 직접 부르지 않던 것(6단계 3, 2026-12-23).
 * 기한 바로 지난 것과 아직 안 지난 것을 함께 만들고 일을 한 번 돌려, 지난 것만 바뀌는지 본다. 서버 계정(shop) 권한으로 도는지도 같이 확인됨.
 * 다른 일(입금 기한 취소·자동 구매확정·분리보관·파기·등급·관리자 기록·판매상태)은 이미 다른 시험이 부름.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ScheduledJobsTest {

    /** 가짜 결제 대행사(FakeGateway)를 진짜 대신 쓰도록 바꿔 끼우는 시험용 설정. */
    @TestConfiguration
    static class FakeConfig {
        /** 시험에서 쓸 가짜 대행사를 만든다. 진짜보다 먼저 쓰이게 한다(@Primary). */
        @Bean @Primary FakeGateway fakeGateway() { return new FakeGateway(); }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderJobs orderJobs;
    @Autowired PaymentJobs paymentJobs;
    @Autowired WithdrawnPhoneHashCleaner phoneCleaner;
    @Autowired com.shoppingmall.common.JobSteps steps;
    final LocalDateTime now = LocalDateTime.now().withNano(0);

    /** 30,000원짜리 시험 상품과 단품(검정·M, 재고 10)을 넣고 단품 번호를 돌려준다. */
    long variant() {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZJ" + System.nanoTime() % 1_000_000, "일시험", now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,30000,'NONE')", pid, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", pid, "ZJV" + pid);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 기한이 지난 비회원 장바구니만 담은 상품과 함께 지우고, 기한 전 장바구니와 회원 장바구니는 남기는지 검사한다. */
    @Test
    void 만료된_비회원_장바구니만_담은_상품과_함께_지운다() throws Exception {
        long v = variant();
        long[] carts = new long[2];
        for (int i = 0; i < 2; i++) {
            var s = new MockHttpSession();   // 쿠키가 없는 새 손님
            mvc.perform(post("/api/cart/items").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"productVariantId\":" + v + ",\"quantity\":1}"))
                    .andExpect(status().is2xxSuccessful());
            carts[i] = jdbc.queryForObject("SELECT c.cart_id FROM cart c JOIN cart_item ci ON ci.cart_id = c.cart_id WHERE c.member_id IS NULL AND ci.product_variant_id = ? "
                    + "AND c.cart_id NOT IN (?) ORDER BY c.cart_id DESC LIMIT 1", Long.class, v, i == 0 ? -1 : carts[0]);
        }
        jdbc.update("UPDATE cart SET created_at = ?, expires_at = ? WHERE cart_id = ?", now.minusDays(31), now.minusMinutes(1), carts[0]);   // 기한 지남(만든 일시도 앞으로: 만료 > 만든 일시)
        jdbc.update("UPDATE cart SET expires_at = ? WHERE cart_id = ?", now.plusDays(1), carts[1]);      // 아직
        assertThat(orderJobs.deleteExpiredGuestCarts()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE cart_id = ?", Integer.class, carts[0])).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE cart_id = ?", Integer.class, carts[0])).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item WHERE cart_id = ?", Integer.class, carts[1])).isEqualTo(1);
        // 회원 장바구니는 만료일시가 없어 지우지 않음
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE member_id IS NOT NULL AND expires_at IS NOT NULL", Integer.class)).isZero();
    }

    /** 결제 IP·환불 계좌는 90일, 대행사 요청 원문은 파기예정일이 지난 것만 비우고, 기한 전 것은 그대로 두는지 검사한다. */
    @Test
    void 결제_개인정보는_기한이_지난_것만_비운다() throws Exception {
        long v = variant();
        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"loginId\":\"user05\",\"password\":\"Test12345!\"}")).andReturn();
        if (r.getRequest().getSession(false) instanceof MockHttpSession n) s = n;
        long[] pays = new long[2];
        for (int i = 0; i < 2; i++) {
            String json = "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":"
                    + v + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}";
            long orderId = ((Number) JsonPath.read(mvc.perform(post("/api/orders").session(s).contentType(MediaType.APPLICATION_JSON).content(json))
                    .andReturn().getResponse().getContentAsString(), "$.orderId")).longValue();
            String st = mvc.perform(post("/api/orders/" + orderId + "/payments").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"CARD\"}"))
                    .andReturn().getResponse().getContentAsString();
            mvc.perform(post("/api/payments/confirm").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\""
                    + JsonPath.read(st, "$.paymentRequestKey") + "\",\"amount\":" + JsonPath.read(st, "$.amount") + "}")).andExpect(status().isOk());
            pays[i] = jdbc.queryForObject("SELECT p.payment_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                    + "WHERE pc.order_id = ? AND p.payment_status_code = 'PAID'", Long.class, orderId);
        }
        // 0번: 결제요청 91일 전, 원문 파기예정 지남 / 1번: 89일 전, 파기예정 전
        jdbc.update("UPDATE payment SET payment_requested_at = ?, payment_ip_address = '10.0.0.1' WHERE payment_id = ?", now.minusDays(91), pays[0]);
        jdbc.update("UPDATE payment SET payment_requested_at = ?, payment_ip_address = '10.0.0.2' WHERE payment_id = ?", now.minusDays(89), pays[1]);
        jdbc.update("UPDATE payment_provider_request SET provider_requested_at = ?, provider_responded_at = CASE WHEN provider_responded_at IS NULL THEN NULL ELSE ? END, "
                + "raw_text_destroy_due_at = ? WHERE payment_id = ?", now.minusDays(91), now.minusDays(91), now.minusMinutes(1), pays[0]);   // 파기예정 > 요청일시
        jdbc.update("UPDATE payment_provider_request SET raw_text_destroy_due_at = ? WHERE payment_id = ?", now.plusDays(1), pays[1]);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_provider_request WHERE payment_id = ? AND provider_request_raw_text IS NOT NULL", Integer.class, pays[0])).isPositive();
        // 환불 계좌: 마친 지 91일 / 89일
        long[] refunds = new long[2];
        for (int i = 0; i < 2; i++) {
            long orderId = jdbc.queryForObject("SELECT pc.order_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE p.payment_id = ?", Long.class, pays[i]);
            LocalDateTime done = now.minusDays(i == 0 ? 91 : 89);
            jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, refund_amount, refund_due_at, refund_status_code, "
                    + "refund_bank_code, refund_account_number, refund_account_holder_name, refund_requested_at, refund_completed_at) VALUES (?, 'ETC', 0, 0, 0, ?, 'DONE', '088', 'enc-acct', 'enc-name', ?, ?)",
                    orderId, done, done.minusDays(1), done);
            refunds[i] = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }
        paymentJobs.destroyExpiredPersonalData();
        assertThat(jdbc.queryForObject("SELECT payment_ip_address FROM payment WHERE payment_id = ?", String.class, pays[0])).isNull();
        assertThat(jdbc.queryForObject("SELECT payment_ip_address FROM payment WHERE payment_id = ?", String.class, pays[1])).isEqualTo("10.0.0.2");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_provider_request WHERE payment_id = ? AND (provider_request_raw_text IS NOT NULL OR provider_response_raw_text IS NOT NULL)",
                Integer.class, pays[0])).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_provider_request WHERE payment_id = ? AND provider_request_raw_text IS NOT NULL", Integer.class, pays[1])).isPositive();
        assertThat(jdbc.queryForObject("SELECT refund_account_number FROM refund WHERE refund_id = ?", String.class, refunds[0])).isNull();
        assertThat(jdbc.queryForObject("SELECT refund_bank_code FROM refund WHERE refund_id = ?", String.class, refunds[0])).isNull();
        assertThat(jdbc.queryForObject("SELECT refund_account_number FROM refund WHERE refund_id = ?", String.class, refunds[1])).isEqualTo("enc-acct");
    }

    /** 탈퇴 회원의 휴대전화 해시는 탈퇴 뒤 30일이 지난 것만 비우는지 검사한다. */
    @Test
    void 탈퇴휴대전화해시는_30일이_지난_것만_비운다() {
        var ids = jdbc.queryForList("SELECT member_id FROM member WHERE member_status_code = 'WITHDRAWN' ORDER BY member_id LIMIT 2", Long.class);
        assertThat(ids).as("예시 데이터에 탈퇴 회원 2명").hasSize(2);
        jdbc.update("UPDATE member SET withdrawn_at = ?, personal_data_removed_at = CASE WHEN personal_data_removed_at IS NULL THEN NULL ELSE ? END, withdrawn_phone_hash = 'hash-old' WHERE member_id = ?", now.minusDays(31), now.minusDays(31), ids.get(0));
        jdbc.update("UPDATE member SET withdrawn_at = ?, personal_data_removed_at = CASE WHEN personal_data_removed_at IS NULL THEN NULL ELSE ? END, withdrawn_phone_hash = 'hash-new' WHERE member_id = ?", now.minusDays(29), now.minusDays(29), ids.get(1));
        assertThat(phoneCleaner.clean()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT withdrawn_phone_hash FROM member WHERE member_id = ?", String.class, ids.get(0))).isNull();
        assertThat(jdbc.queryForObject("SELECT withdrawn_phone_hash FROM member WHERE member_id = ?", String.class, ids.get(1))).isEqualTo("hash-new");
    }

    /** 여러 건을 처리하다 한 건이 실패해도 그 건의 변경만 되돌리고 나머지는 처리하는지 검사한다. */
    @Test
    void 한_건이_실패해도_그_건만_되돌리고_나머지는_처리한다() {
        long[] v = {variant(), variant(), variant()};
        int done = steps.each("시험", java.util.List.of(0, 1, 2), i -> {
            jdbc.update("UPDATE product_variant SET stock_quantity = 99 WHERE product_variant_id = ?", v[i]);
            if (i == 1) throw new IllegalStateException("일부러 실패");   // 바꾼 뒤 실패 → 이 건의 변경만 되돌아가야 함
            return true;
        });
        assertThat(done).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT stock_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, v[0])).isEqualTo(99);
        assertThat(jdbc.queryForObject("SELECT stock_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, v[1])).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT stock_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, v[2])).isEqualTo(99);
    }
}
