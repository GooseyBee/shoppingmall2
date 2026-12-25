package com.shoppingmall.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.member.service.GradeService;
import com.shoppingmall.member.service.GradeService.GradeEdit;

/** 회원 등급(5-25 ◆): 기준 고치기 약속(기본 등급 하나·순번·금액 순서·회원 있는 등급 못 끔), 정기 산정(기간 안 확정 구매금액으로 오르고 내림). 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GradeFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired GradeService grades;

    final LocalDateTime now = LocalDateTime.now().withNano(0);

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 문제없으면 null을 돌려주는 도우미 */
    static String code(Runnable r) {
        try {
            r.run();
            return null;
        } catch (com.shoppingmall.common.web.ApiException e) {
            return e.getCode();
        }
    }

    /** DB의 등급 한 줄을 읽어, 넘긴 값(최소 금액·순번·사용 여부)만 바꾼 고치기 요청을 만들어 돌려줌 */
    GradeEdit edit(long id, Integer min, Integer sort, Boolean used) {
        var g = jdbc.queryForMap("SELECT * FROM member_grade WHERE member_grade_id = ?", id);
        return new GradeEdit((String) g.get("member_grade_name"), min != null ? min : ((Number) g.get("minimum_purchase_amount")).intValue(),
                (Integer) g.get("calculation_month_count"), (BigDecimal) g.get("extra_point_rate"), sort != null ? sort : ((Number) g.get("sort_sequence")).intValue(),
                used != null ? used : (Boolean) g.get("is_used"));
    }

    /** 등급 기준을 고칠 때 기본 등급 금액, 같은 순번, 금액 순서, 회원 있는 등급 끄기, 같은 이름, 잘못된 적립률을 막고, 바른 값은 저장해야 함 */
    @Test
    void 기준을_고칠때_기본등급_순번_금액순서를_지킴() {
        assertThat(code(() -> grades.save(1L, edit(1, 1000, null, null), 1))).isEqualTo("BASE_GRADE");
        assertThat(code(() -> grades.save(2L, edit(2, null, 3, null), 1))).isEqualTo("SAME_SORT");
        assertThat(code(() -> grades.save(3L, edit(3, 100, null, null), 1))).isEqualTo("MINIMUM_ORDER");
        assertThat(code(() -> grades.save(1L, edit(1, null, null, false), 1))).isEqualTo("GRADE_IN_USE");
        assertThat(code(() -> grades.save(null, new GradeEdit("VIP", 9_000_000, 12, new BigDecimal("4.0"), 50, true), 1))).isEqualTo("SAME_GRADE_NAME");
        assertThat(code(() -> grades.save(null, new GradeEdit("시험최고등급", 9_000_000, 12, new BigDecimal("25"), 50, true), 1))).isEqualTo("INVALID_RATE");
        long id = grades.save(null, new GradeEdit("시험최고등급", 9_000_000, 12, new BigDecimal("4.5"), 50, true), 1);
        assertThat(jdbc.queryForObject("SELECT extra_point_rate FROM member_grade WHERE member_grade_id = ?", BigDecimal.class, id)).isEqualByComparingTo("4.5");
        grades.save(id, new GradeEdit("시험최고등급", 9_000_000, 12, new BigDecimal("4.5"), 50, false), 1);   // 회원이 없으면 끌 수 있음
    }

    /** 기간 안에 구매확정한 금액으로 정기 산정하면 등급이 오르고(두 번 돌려도 그대로), 12개월이 지나면 그 구매가 빠져 내려가야 함 */
    @Test
    void 정기산정은_기간안에_확정한_금액으로_올리고_기간이_지나면_내림() throws Exception {
        var s = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"loginId\":\"user05\",\"password\":\"Test12345!\"}")).andExpect(status().isOk());
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?, '등급시험', 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZG" + System.nanoTime() % 1000000, now.minusDays(1));
        long p = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,6000000,'NONE')", p, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", p, "ZGV" + p);
        long v = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String placed = mvc.perform(post("/api/orders").session(s).contentType(MediaType.APPLICATION_JSON).content("{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"CARD\","
                + "\"items\":[{\"productVariantId\":" + v + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long item = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, ((Number) JsonPath.read(placed, "$.orderId")).longValue());
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CONFIRMED' WHERE order_item_id = ?", item);
        jdbc.update("INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, status_changed_at, change_actor_code, created_at, updated_at) "
                + "VALUES (?, 'DELIVERED', 'CONFIRMED', ?, 'CUSTOMER', ?, ?)", item, now.minusDays(1), now, now);

        var r = grades.calculate(now);
        assertThat(jdbc.queryForObject("SELECT member_grade_id FROM member WHERE member_id = 5", Long.class)).isEqualTo(5L);   // VVIP: 최근 12개월 500만 원 이상
        assertThat(jdbc.queryForObject("SELECT grade_change_reason_code FROM member_grade_history WHERE member_id = 5 AND grade_end_at IS NULL", String.class)).isEqualTo("REGULAR");
        assertThat(jdbc.queryForObject("SELECT created_by FROM member_grade_history WHERE member_id = 5 AND grade_end_at IS NULL", Long.class)).isNull();
        assertThat((Integer) r.get("up")).isGreaterThanOrEqualTo(1);
        assertThat(grades.calculate(now).get("up")).isEqualTo(0);   // 두 번 돌려도 그대로

        var check = grades.check(5, now);
        assertThat(check.get("targetGradeId")).isEqualTo(5L);

        grades.calculate(now.plusMonths(13));   // 12개월이 지나 그 구매는 빠짐
        assertThat(jdbc.queryForObject("SELECT member_grade_id FROM member WHERE member_id = 5", Long.class)).isNotEqualTo(5L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member_grade_history WHERE member_id = 5 AND grade_end_at IS NULL", Integer.class)).isEqualTo(1);
    }
}
