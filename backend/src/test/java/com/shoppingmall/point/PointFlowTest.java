package com.shoppingmall.point;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.order.service.OrderService;

/** 적립금(5-22 ◆): 주문에 쓰기·나눠 담기, 입금 전 취소로 돌려받기, 구매확정 적립, 적립금만으로 주문, 관리자 조정. 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PointFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PointService points;
    @Autowired OrderService orders;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    MockHttpSession session = new MockHttpSession();
    int seq;

    /** 가격을 받아 시험 상품·가격 이력·단품(재고 10)을 넣고, 단품 번호를 돌려준다. */
    long product(int price) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZP" + (++seq) + System.nanoTime() % 100000, "적립시험" + seq, now.minusDays(1));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')", id, now.minusDays(1), price);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", id, "ZPV" + id);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 같은 로그인 세션으로 요청을 보낸다. json이 있으면 본문으로 붙인다. */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    /** 장바구니 경로·카드 결제 주문 요청 JSON을 만든다. point가 있으면 쓸 적립금을 붙인다. */
    String order(String items, Integer point) {
        return "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"CART\",\"paymentMethod\":\"CARD\",\"items\":" + items
                + ",\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}"
                + (point == null ? "" : ",\"usedPointAmount\":" + point) + "}";
    }

    /** 예시 회원 user01로 로그인하고 그 회원 번호를 돌려준다. */
    long member1() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user01\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        return jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user01'", Long.class);
    }

    /** 회원의 적립금 이력 금액을 모두 더한다(잔액과 같아야 함). */
    int sumHistory(long memberId) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, memberId);
    }

    /**
     * 주문에 적립금을 쓰면 상품 금액 비율대로 나눠 담고, 입금 전에 취소하면 그 몫씩 돌려받는지 검사한다.
     * 잔액보다 많이 쓰거나 상품 금액을 넘으면 막는지도 본다.
     */
    @Test
    void 주문에_쓰면_상품마다_나눠_담고_입금전_취소하면_돌려받음() throws Exception {
        long m = member1();
        points.adjust(m, 20000, "시험 적립", 1);
        int before = points.balance(m);
        long a = product(30000), b = product(10000);
        String items = "[{\"productVariantId\":" + a + ",\"quantity\":1},{\"productVariantId\":" + b + ",\"quantity\":1}]";

        call(post("/api/orders/quote"), "{\"items\":" + items + ",\"usedPointAmount\":5000}").andExpect(status().isOk())
                .andExpect(jsonPath("$.usedPointAmount").value(5000)).andExpect(jsonPath("$.pointBalance").value(before));
        call(post("/api/orders"), order(items, before + 1)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_POINT"));
        call(post("/api/orders"), order(items, 40001)).andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.oneOf("POINT_OVER_PRODUCT_AMOUNT", "NOT_ENOUGH_POINT")));

        String placed = call(post("/api/orders"), order(items, 5000)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        var o = jdbc.queryForMap("SELECT used_point_amount, normal_total_amount, delivery_fee_amount, extra_delivery_fee_amount, expected_payment_amount FROM orders WHERE order_id = ?", orderId);
        assertThat(((Number) o.get("used_point_amount")).intValue()).isEqualTo(5000);
        assertThat(((Number) o.get("expected_payment_amount")).intValue()).isEqualTo(40000 - 5000 + ((Number) o.get("delivery_fee_amount")).intValue() + ((Number) o.get("extra_delivery_fee_amount")).intValue());
        List<Integer> shares = jdbc.queryForList("SELECT point_discount_amount FROM order_item WHERE order_id = ? ORDER BY order_item_id", Integer.class, orderId);
        assertThat(shares).containsExactly(3750, 1250);   // 30000:10000, 남는 원은 마지막
        assertThat(points.balance(m)).isEqualTo(before - 5000);
        assertThat(sumHistory(m)).isEqualTo(points.balance(m));   // 잔액 = 이력 합

        call(post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}").andExpect(status().isOk());
        assertThat(points.balance(m)).isEqualTo(before);
        // 상품마다 취소되며 그 몫씩 돌려줌(3750 + 1250)
        assertThat(jdbc.queryForList("SELECT point_change_amount FROM point_history WHERE order_id = ? AND point_change_type_code = 'USE_CNCL' ORDER BY point_history_id", Integer.class, orderId))
                .containsExactly(3750, 1250);
        call(get("/api/members/me/points"), null).andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(before))
                .andExpect(jsonPath("$.rows[0].typeCode").value("USE_CNCL"));
    }

    /** 구매확정하면 기본 적립률과 등급 추가 적립률을 합쳐 한 번만 적립하는지 검사한다(조건 298, D328). */
    @Test
    void 구매확정하면_기본_적립률과_등급_추가적립률을_합쳐_한번만_적립() throws Exception {
        long m = member1();
        jdbc.update("UPDATE member SET member_grade_id = 3 WHERE member_id = ?", m);   // 골드 1.0%
        long a = product(30000);
        String placed = call(post("/api/orders"), order("[{\"productVariantId\":" + a + ",\"quantity\":1}]", null)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        long item = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
        assertThat(jdbc.queryForObject("SELECT expected_member_point_amount FROM order_item WHERE order_item_id = ?", Integer.class, item)).isEqualTo(300);
        // 기본 몫 = 결제금액 × 주문일시 정책의 기본적립률(시험 데이터 1.0%, 조건 298·D328)
        assertThat(jdbc.queryForObject("SELECT expected_product_point_amount FROM order_item WHERE order_item_id = ?", Integer.class, item)).isEqualTo(300);
        int before = points.balance(m);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'DELIVERED' WHERE order_item_id = ?", item);
        assertThat(orders.confirm(orderId, item, "CUSTOMER")).isTrue();
        assertThat(points.balance(m)).isEqualTo(before + 600);
        points.afterStatus(item, "CONFIRMED");   // 다시 불려도 두 번 적립하지 않음
        assertThat(points.balance(m)).isEqualTo(before + 600);
    }

    /** 나눈 줄이 취소되면 그 줄의 적립금 몫만 한 번 돌려주는지 검사한다. */
    @Test
    void 나눈_줄이_취소되면_그_줄의_몫만_돌려줌() throws Exception {
        long m = member1();
        points.adjust(m, 10000, "시험 적립", 1);
        long a = product(30000), b = product(10000);
        String placed = call(post("/api/orders"), order("[{\"productVariantId\":" + a + ",\"quantity\":1},{\"productVariantId\":" + b + ",\"quantity\":1}]", 4000))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        long second = jdbc.queryForObject("SELECT MAX(order_item_id) FROM order_item WHERE order_id = ?", Long.class, orderId);
        int before = points.balance(m);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED' WHERE order_item_id = ?", second);
        points.afterStatus(second, "CANCELED");
        assertThat(points.balance(m)).isEqualTo(before + 1000);   // 4000의 1/4
        points.afterStatus(second, "CANCELED");
        assertThat(points.balance(m)).isEqualTo(before + 1000);   // 이미 돌려준 만큼은 다시 안 줌
    }

    /** 적립금으로 모두 내면 결제 없이 바로 배송준비중이 되고, 내 주문에 보이며 장바구니 줄도 지우는지 검사한다(조건 10). */
    @Test
    void 적립금으로_모두_내면_결제없이_바로_배송준비중이고_내_주문에_보임() throws Exception {
        long m = member1();
        long a = product(200000);
        points.adjust(m, 200000, "시험 적립", 1);
        String q = call(post("/api/orders/quote"), "{\"items\":[{\"productVariantId\":" + a + ",\"quantity\":1}],\"postalCode\":\"04524\"}").andReturn().getResponse().getContentAsString();
        int fee = JsonPath.read(q, "$.deliveryFeeAmount");
        org.junit.jupiter.api.Assumptions.assumeTrue(fee == 0, "무료 배송 기준이 20만 원보다 높음");
        call(post("/api/cart/items"), "{\"productVariantId\":" + a + ",\"quantity\":1}").andExpect(status().isOk());   // 장바구니에서 주문
        String placed = call(post("/api/orders"), order("[{\"productVariantId\":" + a + ",\"quantity\":1}]", 200000)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.expectedPaymentAmount").value(0)).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        assertThat(jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_id = ?", String.class, orderId)).isEqualTo("PREPARING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_collection WHERE order_id = ?", Integer.class, orderId)).isZero();
        assertThat(jdbc.queryForObject("SELECT payment_expires_at FROM orders WHERE order_id = ?", LocalDateTime.class, orderId)).isNull();
        call(get("/api/members/me/orders"), null).andExpect(jsonPath("$[?(@.orderId == " + orderId + ")]").isNotEmpty());
        // 결제가 없어도 주문한 장바구니 줄은 지움(조건 10)
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item ci JOIN cart c ON c.cart_id = ci.cart_id WHERE c.member_id = ? AND ci.product_variant_id = ?",
                Integer.class, m, a)).isZero();
    }

    /** 관리자 적립금 조정은 사유가 있어야 하고, 잔액보다 많이 뺄 수 없는지 검사한다. 나눠 담기 계산(allocate)도 본다. */
    @Test
    void 관리자_조정은_사유가_있어야_하고_잔액보다_많이_뺄_수_없음() throws Exception {
        long m = member1();
        int b = points.balance(m);
        assertThat(code(() -> points.adjust(m, 1000, " ", 1))).isEqualTo("REASON_REQUIRED");
        assertThat(code(() -> points.adjust(m, 0, "x", 1))).isEqualTo("INVALID_POINT_AMOUNT");
        assertThat(code(() -> points.adjust(m, -(b + 1), "회수", 1))).isEqualTo("NOT_ENOUGH_POINT");
        points.adjust(m, 700, "보상", 1);
        var h = jdbc.queryForMap("SELECT point_change_type_code, point_balance_after_amount, worker_id FROM point_history WHERE member_id = ? ORDER BY point_history_id DESC LIMIT 1", m);
        assertThat(h.get("point_change_type_code")).isEqualTo("ADJ");
        assertThat(((Number) h.get("point_balance_after_amount")).intValue()).isEqualTo(b + 700);
        assertThat(sumHistory(m)).isEqualTo(points.balance(m));
        assertThat(PointService.allocate(100, new int[] {1, 1, 1})).containsExactly(33, 33, 34);
    }

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 아니면 null을 돌려준다. */
    static String code(Runnable r) {
        try {
            r.run();
            return null;
        } catch (ApiException e) {
            return e.getCode();
        }
    }

    // ───────── 적립금 설계(D319~D329, 조건 283~299) ─────────

    /** 어제부터 적용되는 정책 한 줄(시험 동안만, 끝나면 되돌림) */
    void policyFromYesterday(String rate, int min, int maxRate, int months) {
        jdbc.update("INSERT INTO point_policy (policy_start_at, base_point_rate, min_use_point_amount, max_use_point_rate, point_expire_month_count, created_at, updated_at) "
                + "VALUES (?,?,?,?,?,?,?)", now.minusDays(1), new java.math.BigDecimal(rate), min, maxRate, months, now.minusDays(2), now.minusDays(2));
    }

    /** 적립금 사용 한도가 주문일시 정책의 최소 금액·최대 비율을 따르고, 0원은 늘 되는지 검사한다(조건 298, D329). */
    @Test
    void 사용_한도는_주문일시_정책의_최소_금액과_최대_비율을_따르고_0원은_늘_됨() throws Exception {
        long m = member1();
        points.adjust(m, 30000, "시험 적립", 1);
        policyFromYesterday("2.0", 1000, 50, 36);
        long a = product(30000);
        String items = "[{\"productVariantId\":" + a + ",\"quantity\":1}]";
        call(post("/api/orders/quote"), "{\"items\":" + items + ",\"usedPointAmount\":0}").andExpect(status().isOk())
                .andExpect(jsonPath("$.minUsePointAmount").value(1000)).andExpect(jsonPath("$.maxUsePointAmount").value(15000))
                .andExpect(jsonPath("$.expectedPointAmount").value(600 + PointService.memberPoint(30000, points.gradeRate(m))));   // 기본 2.0% + 등급 몫
        call(post("/api/orders/quote"), "{\"items\":" + items + ",\"usedPointAmount\":999}").andExpect(jsonPath("$.code").value("POINT_UNDER_MIN"));
        call(post("/api/orders"), order(items, 15001)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("POINT_OVER_MAX_RATE"));
        String placed = call(post("/api/orders"), order(items, 15000)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        // 기본 몫은 적립금을 뺀 결제금액 15000 × 2.0% = 300(조건 298, D329)
        assertThat(jdbc.queryForObject("SELECT expected_product_point_amount FROM order_item WHERE order_id = ?", Integer.class, orderId)).isEqualTo(300);
    }

    /** 탈퇴하면 남은 적립금을 소멸 한 줄로 0원으로 만드는지 검사한다. */
    @Test
    void 탈퇴하면_남은_적립금을_소멸_한_줄로_0으로() throws Exception {
        long m = member1();
        points.adjust(m, 7000, "시험 적립", 1);
        int bal = points.balance(m);
        call(post("/api/members/me/withdraw"), "{\"password\":\"Test12345!\"}").andExpect(status().isOk());
        assertThat(points.balance(m)).isZero();
        var last = jdbc.queryForMap("SELECT point_change_type_code, point_change_amount, point_balance_after_amount, order_id FROM point_history WHERE member_id = ? ORDER BY point_history_id DESC LIMIT 1", m);
        assertThat(last.get("point_change_type_code")).isEqualTo("EXPIRE");
        assertThat(((Number) last.get("point_change_amount")).intValue()).isEqualTo(-bal);
        assertThat(((Number) last.get("point_balance_after_amount")).intValue()).isZero();
        assertThat(last.get("order_id")).isNull();
        assertThat(sumHistory(m)).isZero();
    }

    @Autowired PointJobs pointJobs;

    /** 마지막 적립 뒤 소멸 개월 수가 지나면 하루 한 번 도는 일에서 소멸시키는지 검사한다. */
    @Test
    void 마지막_적립_뒤_소멸_개월이_지나면_하루_한번_일에서_소멸() throws Exception {
        long m = member1();
        long a = product(30000);
        String placed = call(post("/api/orders"), order("[{\"productVariantId\":" + a + ",\"quantity\":1}]", null)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        long item = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'DELIVERED' WHERE order_item_id = ?", item);
        assertThat(orders.confirm(orderId, item, "CUSTOMER")).isTrue();
        // 다른 시험 데이터의 적립(EARN·+ADJ)도 지금으로 당겨, 이 회원은 방금 적립한 것만 보게 함
        jdbc.update("UPDATE point_history SET point_changed_at = ? WHERE member_id = ? AND (point_change_type_code = 'EARN' OR (point_change_type_code = 'ADJ' AND point_change_amount > 0))", now, m);
        assertThat(points.expireIfOld(m, now)).isFalse();   // 방금 적립: 그대로
        int bal = points.balance(m);
        assertThat(bal).isPositive();
        jdbc.update("UPDATE point_history SET point_changed_at = ? WHERE member_id = ? AND (point_change_type_code = 'EARN' OR (point_change_type_code = 'ADJ' AND point_change_amount > 0))", now.minusMonths(36).minusDays(1), m);
        assertThat(points.expireTargets(now)).contains(m);
        assertThat(pointJobs.expireOld()).isPositive();
        assertThat(points.balance(m)).isZero();
        assertThat(jdbc.queryForObject("SELECT point_change_amount FROM point_history WHERE member_id = ? AND point_change_type_code = 'EXPIRE' ORDER BY point_history_id DESC LIMIT 1", Integer.class, m)).isEqualTo(-bal);
        assertThat(points.expireTargets(now)).doesNotContain(m);   // 잔액이 없으면 다시 안 고름
    }

    /** 적립금 이력의 CHECK 제약(소멸은 빼기만·주문 없이 됨, 조정 사유는 빈 글 안 됨)이 걸리는지 검사한다(조건 284·286·289). */
    @Test
    void 이력_CHECK_소멸은_빼기만_주문없이_되고_조정사유는_빈_글_안됨() throws Exception {
        long m = member1();
        String sql = "INSERT INTO point_history (member_id, point_change_type_code, point_change_amount, point_balance_after_amount, point_changed_at, order_id, point_change_reason_content, worker_id) VALUES (?,?,?,?,?,?,?,?)";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(sql, m, "EXPIRE", 100, 0, now, null, null, null))
                .hasMessageContaining("ck_point_history_sign");   // 조건 284
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(sql, m, "ADJ", 100, 0, now, null, "   ", 1))
                .hasMessageContaining("ck_point_history_adjust");   // 조건 289
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(sql, m, "USE", -100, 0, now, null, null, null))
                .hasMessageContaining("ck_point_history_order");   // 조건 286
        jdbc.update(sql, m, "EXPIRE", -100, 0, now, null, null, null);   // 조건 286: 소멸은 주문 없이 됨
    }

    /** 탈퇴한 뒤 주문이 취소돼 돌아온 적립금은 같은 때 소멸해 0원이 되는지 검사한다(D330). */
    @Test
    void 탈퇴한_뒤_주문이_취소돼_돌아온_적립금은_같은_때_소멸해_0원() throws Exception {
        long m = member1();
        points.adjust(m, 10000, "시험 적립", 1);
        long a = product(30000);
        String placed = call(post("/api/orders"), order("[{\"productVariantId\":" + a + ",\"quantity\":1}]", 5000)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        long item = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
        call(post("/api/members/me/withdraw"), "{\"password\":\"Test12345!\"}").andExpect(status().isOk());   // 입금 전 주문이 남은 채 탈퇴
        assertThat(points.balance(m)).isZero();
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED' WHERE order_item_id = ?", item);
        points.afterStatus(item, "CANCELED");
        assertThat(points.balance(m)).isZero();   // D330
        assertThat(jdbc.queryForList("SELECT CONCAT(point_change_type_code, ':', point_change_amount, ':', point_balance_after_amount) FROM point_history "
                + "WHERE member_id = ? ORDER BY point_history_id DESC LIMIT 2", String.class, m)).containsExactly("EXPIRE:-5000:0", "USE_CNCL:5000:5000");
        assertThat(sumHistory(m)).isZero();
    }

    /** 조정으로만 받은 잔액도 3년 뒤 소멸하고, 소멸 뒤 다시 조정한 것은 다음 날 일에서 남는지 검사한다(D331). */
    @Test
    void 조정으로만_받은_잔액도_3년_뒤_소멸하고_소멸_뒤_조정은_다음날_남음() throws Exception {
        long m = member1();
        points.adjust(m, 1000, "시험 적립", 1);
        // 이 회원의 적립(EARN·+ADJ)을 모두 37개월 전으로: ADJ만 있어도 대상(D331)
        jdbc.update("UPDATE point_history SET point_changed_at = ? WHERE member_id = ? AND (point_change_type_code = 'EARN' OR (point_change_type_code = 'ADJ' AND point_change_amount > 0))", now.minusMonths(37), m);
        assertThat(points.expireTargets(now)).contains(m);
        assertThat(points.expireIfOld(m, now)).isTrue();
        assertThat(points.balance(m)).isZero();
        // 소멸 뒤 관리자가 다시 지급: 마지막 적립이 오늘이라 다음 날 일에서 안 사라짐
        points.adjust(m, 3000, "다시 지급", 1);
        assertThat(points.expireTargets(now.plusDays(1))).doesNotContain(m);
        assertThat(points.expireIfOld(m, now.plusDays(1))).isFalse();
        assertThat(points.balance(m)).isEqualTo(3000);
    }
}
