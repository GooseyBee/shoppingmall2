package com.shoppingmall.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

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

/** 관제 화면의 실시간 숫자: 권한, 숫자가 DB와 맞는지, 손님 종류·시도 가리기, 개인정보가 실리지 않는지 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LiveStatsTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired LiveStatsService live;
    @Autowired PageVisits visits;

    MockHttpSession admin = new MockHttpSession();

    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        call(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(call(get("/api/admin/auth/two-factor/setup"), null).andReturn().getResponse().getContentAsString(), "$.secret");
        call(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    @Test
    void 로그인하지_않으면_못_보고_결제_보기_권한이_없어도_못_봄() throws Exception {
        mvc.perform(get("/api/admin/stats/live")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/stats/live/stream")).andExpect(status().isUnauthorized());
        admin("live02", 2);      // 상품 역할: 결제 메뉴 권한 없음
        call(get("/api/admin/stats/live"), null).andExpect(status().isForbidden());
        call(get("/api/admin/stats/live/stream"), null).andExpect(status().isForbidden());
    }

    @Test
    void 전체_관리자는_한_장을_받고_60분_칸이_빈칸_없이_채워짐() throws Exception {
        admin("live01", 1);
        call(get("/api/admin/stats/live"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.minutes.length()").value(60))
                .andExpect(jsonPath("$.today.paidCount").isNumber())
                .andExpect(jsonPath("$.shoppers.AI.count").isNumber())
                .andExpect(jsonPath("$.flow.PREPARING").isNumber())
                .andExpect(jsonPath("$.hours.length()").value(24))
                .andExpect(jsonPath("$.aging.length()").value(4))
                .andExpect(jsonPath("$.pulse.approved").isNumber())
                .andExpect(jsonPath("$.aiBudget.limitUsd").value(org.hamcrest.Matchers.lessThanOrEqualTo(7.0)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 숫자가_DB와_맞고_이름과_주소는_실리지_않음() {
        // 시험 DB에 있는 가장 최근 승인 결제의 바로 뒤를 '지금'으로 삼음
        Timestamp last = jdbc.queryForObject("SELECT MAX(payment_approved_at) FROM payment", Timestamp.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(last != null, "시험 DB에 승인된 결제가 없음");
        LocalDateTime now = last.toLocalDateTime().plusMinutes(1);
        LocalDateTime dayStart = now.toLocalDate().atStartOfDay();
        Map<String, Object> s = live.build(now);
        Map<String, Object> today = (Map<String, Object>) s.get("today");
        long paid = jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE payment_requested_at >= ? AND payment_approved_at IS NOT NULL", Long.class, dayStart);
        long amount = jdbc.queryForObject("SELECT COALESCE(SUM(approved_payment_amount), 0) FROM payment WHERE payment_requested_at >= ? AND payment_approved_at IS NOT NULL", Long.class, dayStart);
        assertThat(today.get("paidCount")).isEqualTo(paid);
        assertThat(today.get("paidAmount")).isEqualTo(amount);
        assertThat(paid).isPositive();
        // 분 단위 합과 손님 종류 합이 어긋나지 않음
        List<Map<String, Object>> minutes = (List<Map<String, Object>>) s.get("minutes");
        assertThat(minutes).hasSize(60);
        assertThat(minutes.stream().mapToLong(m -> (long) m.get("amount")).sum()).isPositive().isLessThanOrEqualTo(amount + 1_000_000_000L);
        Map<String, Map<String, Object>> shoppers = (Map<String, Map<String, Object>>) s.get("shoppers");
        assertThat(shoppers.values().stream().mapToLong(m -> (long) m.get("count")).sum()).isEqualTo(paid);
        // 분봉: 결제가 있는 분은 최저 <= 시작·끝 <= 최고, 없는 분은 분봉 칸이 없음
        for (Map<String, Object> m : minutes) {
            if ((long) m.get("count") == 0) { assertThat(m).doesNotContainKey("open"); continue; }
            long open = (long) m.get("open"), high = (long) m.get("high"), low = (long) m.get("low"), close = (long) m.get("close");
            assertThat(low).isLessThanOrEqualTo(Math.min(open, close));
            assertThat(high).isGreaterThanOrEqualTo(Math.max(open, close));
            assertThat((long) m.get("amount")).isGreaterThanOrEqualTo(high);
        }
        // 점 그림·시간별·기다린 날·흐름: 개수가 다른 숫자와 어긋나지 않음
        List<List<Object>> points = (List<List<Object>>) s.get("points");
        assertThat(points).isNotEmpty().hasSizeLessThanOrEqualTo(600);
        assertThat(points.get(0)).hasSize(5);
        assertThat(points.stream().filter(pt -> (int) pt.get(4) == 0).count()).isEqualTo(minutes.stream().mapToLong(m -> (long) m.get("count")).sum());
        List<Map<String, Object>> hourList = (List<Map<String, Object>>) s.get("hours");
        assertThat(hourList).hasSize(24);
        assertThat(hourList.stream().mapToLong(h -> (long) h.get("today")).sum()).isLessThanOrEqualTo(paid);
        List<Map<String, Object>> aging = (List<Map<String, Object>>) s.get("aging");
        assertThat(aging.stream().mapToLong(a -> (long) a.get("count")).sum()).isEqualTo(((Map<String, Long>) s.get("flow")).get("PREPARING"));
        Map<String, Object> pulse = (Map<String, Object>) s.get("pulse");
        assertThat((long) pulse.get("approved")).isLessThanOrEqualTo((long) minutes.get(59).get("count") + (long) minutes.get(58).get("count"));
        List<Map<String, Object>> movers = (List<Map<String, Object>>) s.get("movers");
        assertThat(movers).isNotEmpty().hasSizeLessThanOrEqualTo(12);
        assertThat(movers.get(0).keySet()).containsExactlyInAnyOrder("productName", "quantity", "amount", "lastAt");
        assertThat((long) movers.get(0).get("quantity")).isGreaterThanOrEqualTo((long) movers.get(movers.size() - 1).get("quantity"));
        List<Map<String, Object>> events = (List<Map<String, Object>>) s.get("events");
        assertThat(events).isNotEmpty().hasSizeLessThanOrEqualTo(LiveStatsService.EVENT_LIMIT);
        assertThat(events.get(0).keySet()).containsExactlyInAnyOrder("paymentId", "result", "method", "amount", "at", "orderNumber", "shopper", "channel", "region", "productName", "itemCount");
    }

    @Test
    void 주문요청키와_우편번호로_손님_종류와_시도를_가림() {
        assertThat(LiveStatsService.shopper("ais-a-p01-abc")).isEqualTo("AI");
        assertThat(LiveStatsService.shopper("ais-r-p01-abc")).isEqualTo("RULE");
        assertThat(LiveStatsService.shopper("gen-123")).isEqualTo("HUMAN");
        assertThat(LiveStatsService.shopper(null)).isEqualTo("HUMAN");
        assertThat(List.of("03100", "06236", "10881", "18111", "21999", "24001", "30100", "34126", "41931", "44700", "48058", "61945", "63100").stream().map(LiveStatsService::region).toList())
                .containsExactly("서울", "서울", "경기", "경기", "인천", "강원", "세종", "대전", "대구", "울산", "부산", "광주", "제주");
        assertThat(List.of("", "9", "ab123", "00123", "64000", "99999").stream().map(LiveStatsService::region).toList()).containsOnly("모름");
        assertThat(LiveStatsService.region(null)).isEqualTo("모름");
    }

    /** 화면 방문 기록 길: 로그인 없이 받고 언제나 204. 모양이 안 맞는 값은 쌓이지 않음 */
    @Test
    void 화면_방문_기록은_로그인_없이_받고_틀린_값은_버림() throws Exception {
        long before = (long) (int) visits.flow(System.currentTimeMillis()).get("rows");
        mvc.perform(post("/api/visits").contentType(MediaType.APPLICATION_JSON)
                .content("{\"visit\":\"test-visit-0001\",\"page\":\"product\",\"from\":\"list\",\"dwellMillis\":1200}")).andExpect(status().isNoContent());
        mvc.perform(post("/api/visits").contentType(MediaType.APPLICATION_JSON)
                .content("{\"visit\":\"x\",\"page\":\"PRODUCT\",\"dwellMillis\":1200}")).andExpect(status().isNoContent());
        assertThat((long) (int) visits.flow(System.currentTimeMillis()).get("rows")).isEqualTo(before + 1);
    }
}
