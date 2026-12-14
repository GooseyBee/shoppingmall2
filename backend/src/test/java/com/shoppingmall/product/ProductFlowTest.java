package com.shoppingmall.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.product.service.Pricing;
import com.shoppingmall.product.service.SaleStatusAutoChanger;

/**
 * 상품 화면 시험(5-2). 설계 규칙마다 하나씩.
 * 시험용 카테고리·상품을 만들어서 보고, @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SaleStatusAutoChanger autoChanger;

    final LocalDateTime now = LocalDateTime.now().withNano(0);
    long top, child, grandChild;   // 시험용 카테고리 3단계
    int seq = 0;

    @BeforeEach
    void groups() {
        top = group("TESTTOP", "CAT", null, null, null, 1);
        child = group("TESTCHILD", "CAT", top, null, null, 1);
        grandChild = group("TESTGRAND", "CAT", child, null, null, 1);
    }

    long group(String name, String type, Long parent, LocalDateTime start, LocalDateTime end, int sort) {
        jdbc.update("INSERT INTO display_group (display_group_name, display_type_code, parent_display_group_id, "
                + "display_start_at, display_end_at, sort_sequence) VALUES (?,?,?,?,?,?)", name, type, parent, start, end, sort);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 상품 하나 + 지금 가격 + 진열. 가격을 넣지 않으려면 normalPrice 0 */
    long product(String status, LocalDateTime start, LocalDateTime end, int normalPrice, long groupId, int displaySeq) {
        String code = "ZT" + (++seq) + System.nanoTime() % 100000;
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, sale_end_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?,?,?,?,?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", code, "시험상품" + seq, status, start, end);
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (normalPrice > 0) price(id, normalPrice, "NONE", null, null);
        jdbc.update("INSERT INTO display_product (display_group_id, product_id, display_sequence) VALUES (?,?,?)",
                groupId, id, displaySeq);
        return id;
    }

    void price(long productId, int normal, String method, Integer rate, Integer dcPrice) {
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code, "
                + "discount_rate, discount_price) VALUES (?,?,?,?,?,?)", productId, now.minusDays(1), normal, method, rate, dcPrice);
    }

    long variant(long productId, String color, String size, int stock, int reserved, int held) {
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity, "
                        + "reserved_quantity, held_quantity) VALUES (?,?,?,?,?,?,?)", productId, color, size,
                "ZV" + productId + color + size, stock, reserved, held);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    List<Long> ids(String url) throws Exception {
        String body = mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<List<Number>>read(body, "$[*].productId").stream().map(Number::longValue).toList();
    }

    // ───────── 가격(D4) ─────────

    @Test
    void 할인가는_10원단위로_버리고_화면_할인율은_반올림() {
        assertThat(Pricing.of(79000, "RATE", 20, null).salePrice()).isEqualTo(63200);
        Pricing.Price p = Pricing.of(12345, "RATE", 10, null);          // 11110.5 → 11110
        assertThat(p.salePrice()).isEqualTo(11110);
        assertThat(p.discountRate()).isEqualTo(10);                      // 10.004 → 10
        Pricing.Price q = Pricing.of(49000, "PRICE", null, 29000);       // 40.8% → 41
        assertThat(q.salePrice()).isEqualTo(29000);
        assertThat(q.discountRate()).isEqualTo(41);
        assertThat(Pricing.of(39000, "NONE", null, null).discountRate()).isZero();
    }

    // ───────── 목록에 보이는 것(D7, D61, D65, ★5) ─────────

    @Test
    void 준비중_판매종료_기간지남_가격없음은_목록에_없고_일시중지는_보이지만_못삼() throws Exception {
        long onSale = product("ON_SALE", now.minusDays(3), null, 10000, grandChild, 1);
        long pause = product("PAUSE", now.minusDays(3), null, 10000, grandChild, 2);
        product("READY", now.plusDays(3), null, 10000, grandChild, 3);
        product("END", now.minusDays(9), now.minusDays(1), 10000, grandChild, 4);
        product("ON_SALE", now.minusDays(9), now.minusMinutes(1), 10000, grandChild, 5);   // 자동 전환 전이지만 종료 시각 지남
        product("ON_SALE", now.minusDays(3), null, 0, grandChild, 6);                       // 지금 가격 없음
        for (long id : List.of(onSale, pause)) variant(id, "BK", "M", 5, 0, 0);

        assertThat(ids("/api/display-groups/" + grandChild + "/products")).containsExactly(onSale, pause);
        mvc.perform(get("/api/display-groups/" + grandChild + "/products"))
                .andExpect(jsonPath("$[0].purchasable").value(true))
                .andExpect(jsonPath("$[1].purchasable").value(false));
    }

    @Test
    void 상위_카테고리에는_하위_카테고리_상품도_메뉴순서대로_보임() throws Exception {
        long second = group("TESTCHILD2", "CAT", top, null, null, 2);
        long a = product("ON_SALE", now.minusDays(1), null, 10000, second, 1);
        long b = product("ON_SALE", now.minusDays(1), null, 10000, grandChild, 2);
        long c = product("ON_SALE", now.minusDays(1), null, 10000, grandChild, 1);
        jdbc.update("INSERT INTO display_product (display_group_id, product_id, display_sequence) VALUES (?,?,9)", second, c);  // 두 곳에 진열

        // 메뉴 순서: TESTCHILD(그 아래 TESTGRAND) → TESTCHILD2. 같은 상품은 한 번만
        assertThat(ids("/api/display-groups/" + top + "/products")).containsExactly(c, b, a);
        assertThat(ids("/api/display-groups/" + second + "/products")).containsExactly(a, c);
    }

    // ───────── 정렬(D10, D11, D12, PRD-07, ★2) ─────────

    @Test
    void 정렬_신상품_가격_인기() throws Exception {
        long old = product("ON_SALE", now.minusDays(30), null, 30000, grandChild, 1);
        long mid = product("ON_SALE", now.minusDays(10), null, 0, grandChild, 2);
        price(mid, 50000, "RATE", 50, null);   // 할인가 25000
        long fresh = product("ON_SALE", now.minusDays(1), null, 40000, grandChild, 3);
        long vOld = variant(old, "BK", "M", 9, 0, 0), vMid = variant(mid, "BK", "M", 9, 0, 0), vFresh = variant(fresh, "BK", "M", 9, 0, 0);

        String url = "/api/display-groups/" + grandChild + "/products?sort=";
        assertThat(ids(url + "display")).containsExactly(old, mid, fresh);
        assertThat(ids(url + "new")).containsExactly(fresh, mid, old);
        assertThat(ids(url + "price_asc")).containsExactly(mid, old, fresh);      // 25000, 30000, 40000
        assertThat(ids(url + "price_desc")).containsExactly(fresh, old, mid);

        // 판매량: 최근 30일 주문 수량 합, 취소는 뺌, 30일 전 주문은 뺌
        long recent = order(now.minusDays(1)), past = order(now.minusDays(31));
        orderItem(recent, vMid, 3, "PREPARING");
        orderItem(recent, vFresh, 2, "DELIVERED");
        orderItem(recent, vOld, 9, "CANCELED");
        orderItem(past, vOld, 9, "CONFIRMED");
        assertThat(ids(url + "popular")).containsExactly(mid, fresh, old);       // 3, 2, 0
        mvc.perform(get(url + "nope")).andExpect(status().isBadRequest());
    }

    int usedOrders = 0;

    /** 예시 주문을 차례로 하나씩 골라 주문일시만 옮김(시험이 끝나면 되돌림) */
    long order(LocalDateTime orderedAt) {
        long id = jdbc.queryForObject("SELECT order_id FROM orders WHERE member_linked_at IS NULL "
                + "AND personal_data_removed_at IS NULL ORDER BY order_id LIMIT 1 OFFSET " + (usedOrders++), Long.class);
        jdbc.update("UPDATE orders SET payment_expires_at = IF(payment_expires_at IS NULL, NULL, ?), ordered_at = ? WHERE order_id = ?",
                orderedAt.plusMinutes(30), orderedAt, id);
        return id;
    }

    void orderItem(long orderId, long variantId, int qty, String status) {
        jdbc.update("INSERT INTO order_item (order_id, product_variant_id, product_name, color_name, size_name, "
                + "product_variant_code, order_quantity, normal_unit_price, sale_unit_price, product_discount_amount, "
                + "coupon_discount_amount, point_discount_amount, order_item_payment_amount, expected_product_point_amount, "
                + "expected_member_point_amount, expected_coupon_point_amount, order_item_status_code) "
                + "VALUES (?,?,'시험','블랙','M','ZV',?,1000,1000,0,0,0,?,0,0,0,?)", orderId, variantId, qty, qty * 1000, status);
    }

    // ───────── 조건 검색·품절(★3, D252, D256) ─────────

    @Test
    void 색상_사이즈_품절제외로_찾고_모든단품이_품절이면_SoldOut() throws Exception {
        long a = product("ON_SALE", now.minusDays(1), null, 10000, grandChild, 1);
        variant(a, "BK", "M", 5, 0, 0);
        variant(a, "WH", "L", 5, 5, 0);          // 팔 수 있는 개수 0
        long b = product("ON_SALE", now.minusDays(1), null, 10000, grandChild, 2);
        variant(b, "WH", "M", 3, 1, 2);          // 3 − 1 − 2 = 0 → 품절

        String url = "/api/display-groups/" + grandChild + "/products";
        assertThat(ids(url + "?color=WH")).containsExactly(a, b);
        assertThat(ids(url + "?color=WH&size=M")).containsExactly(b);              // 같은 단품에서 색상·사이즈가 맞아야
        assertThat(ids(url + "?color=WH&excludeSoldOut=true")).isEmpty();          // WH는 둘 다 품절
        assertThat(ids(url + "?excludeSoldOut=true")).containsExactly(a);
        assertThat(ids(url + "?color=BK&color=WH&size=M")).containsExactly(a, b);
        mvc.perform(get(url)).andExpect(jsonPath("$[0].soldOut").value(false)).andExpect(jsonPath("$[1].soldOut").value(true));
    }

    // ───────── 기획전(display_group) ─────────

    @Test
    void 기획전은_노출기간_안에만_보임() throws Exception {
        long open = group("TESTEXH1", "EXH", null, now.minusDays(1), now.plusDays(1), 1);
        long closed = group("TESTEXH2", "EXH", null, now.minusDays(9), now.minusDays(1), 1);
        long p = product("ON_SALE", now.minusDays(1), null, 10000, open, 1);
        mvc.perform(get("/api/exhibitions"))
                .andExpect(jsonPath("$[*].displayGroupId", hasItem((int) open)))
                .andExpect(jsonPath("$[*].displayGroupId", not(hasItem((int) closed))));
        assertThat(ids("/api/display-groups/" + open + "/products")).containsExactly(p);
        mvc.perform(get("/api/display-groups/" + closed + "/products")).andExpect(status().isNotFound());
    }

    @Test
    void 카테고리_트리() throws Exception {
        mvc.perform(get("/api/categories"))
                .andExpect(jsonPath("$[?(@.displayGroupId == " + top + ")].children[0].displayGroupName").value(hasItem("TESTCHILD")))
                .andExpect(jsonPath("$[?(@.displayGroupId == " + top + ")].children[0].children[0].displayGroupName").value(hasItem("TESTGRAND")));
    }

    // ───────── 상세(D6, D7, D41, D55, D259, 조건 247) ─────────

    @Test
    void 상세_경로_옵션품절_고시_함께스타일링() throws Exception {
        long p = product("ON_SALE", now.minusDays(1), null, 0, grandChild, 1);
        price(p, 100000, "RATE", 15, null);
        jdbc.update("UPDATE product SET representative_display_group_id = ? WHERE product_id = ?", grandChild, p);
        variant(p, "BK", "L", 5, 0, 0);
        variant(p, "BK", "M", 1, 1, 0);           // 품절 옵션
        long pause = product("PAUSE", now.minusDays(1), null, 10000, grandChild, 2);
        variant(pause, "BK", "M", 0, 0, 0);       // 모두 품절 → Sold Out
        long ready = product("READY", now.plusDays(1), null, 10000, grandChild, 3);
        long end = product("END", now.minusDays(9), now.minusDays(1), 10000, grandChild, 4);
        for (long[] l : new long[][]{{pause, 2}, {ready, 1}, {end, 3}})
            jdbc.update("INSERT INTO product_link (product_id, linked_product_id, product_link_type_code, link_sequence) "
                    + "VALUES (?,?,'STYLING',?)", p, l[0], l[1]);

        mvc.perform(get("/api/products/" + p)).andExpect(status().isOk())
                .andExpect(jsonPath("$.path[*].displayGroupName", contains("TESTTOP", "TESTCHILD", "TESTGRAND")))
                .andExpect(jsonPath("$.price.salePrice").value(85000))
                .andExpect(jsonPath("$.price.discountRate").value(15))
                .andExpect(jsonPath("$.variants[*].size.code", contains("M", "L")))      // 사이즈 정렬순번
                .andExpect(jsonPath("$.variants[0].soldOut").value(true))
                .andExpect(jsonPath("$.variants[1].soldOut").value(false))
                .andExpect(jsonPath("$.purchasable").value(true))
                .andExpect(jsonPath("$.notice.qualityWarrantyStandardContent").isNotEmpty())
                .andExpect(jsonPath("$.stylingWith[*].productId", contains((int) pause)))   // READY·END 숨김
                .andExpect(jsonPath("$.stylingWith[0].soldOut").value(true));

        mvc.perform(get("/api/products/" + ready)).andExpect(status().isNotFound());
        mvc.perform(get("/api/products/" + end)).andExpect(status().isOk())          // 판매종료는 목록에서만 빠짐
                .andExpect(jsonPath("$.purchasable").value(false));
    }

    @Test
    void 예시상품_상세가_설계표의_내용을_모두_보여줌() throws Exception {
        long id = jdbc.queryForObject("SELECT MIN(p.product_id) FROM product p WHERE sale_status_code = 'ON_SALE' "
                + "AND EXISTS (SELECT 1 FROM product_measurement m WHERE m.product_id = p.product_id) "
                + "AND EXISTS (SELECT 1 FROM product_material m WHERE m.product_id = p.product_id) "
                + "AND EXISTS (SELECT 1 FROM product_image m WHERE m.product_id = p.product_id)", Long.class);
        mvc.perform(get("/api/products/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.images[0].imageSequence").value(1))
                .andExpect(jsonPath("$.measurements[0].part.name").isNotEmpty())
                .andExpect(jsonPath("$.materials[0].fiber.name").isNotEmpty())
                .andExpect(jsonPath("$.notice.noticeType.name").isNotEmpty())
                .andExpect(jsonPath("$.variants[0].color.name").isNotEmpty());
    }

    // ───────── 자동 전환(D61) ─────────

    @Test
    void 판매시작_종료_시각이_되면_자동으로_바뀌고_이력에_작업자없이_남음() {
        long start = product("READY", now.minusMinutes(1), null, 10000, grandChild, 1);
        long finish = product("PAUSE", now.minusDays(9), now.minusMinutes(1), 10000, grandChild, 2);
        long both = product("READY", now.minusDays(2), now.minusDays(1), 10000, grandChild, 3);
        long later = product("READY", now.plusDays(1), null, 10000, grandChild, 4);

        autoChanger.run();

        assertThat(saleStatus(start)).isEqualTo("ON_SALE");
        assertThat(saleStatus(finish)).isEqualTo("END");
        assertThat(saleStatus(both)).isEqualTo("END");
        assertThat(saleStatus(later)).isEqualTo("READY");
        assertThat(jdbc.queryForList("SELECT CONCAT(IFNULL(previous_sale_status_code,'-'),'>',changed_sale_status_code, "
                + "':',IFNULL(worker_id,'none')) FROM sale_status_history WHERE product_id = ? "
                + "ORDER BY sale_status_changed_at", String.class, both)).containsExactly("READY>ON_SALE:none", "ON_SALE>END:none");
    }

    String saleStatus(long id) {
        return jdbc.queryForObject("SELECT sale_status_code FROM product WHERE product_id = ?", String.class, id);
    }
}
