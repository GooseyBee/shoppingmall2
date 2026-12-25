package com.shoppingmall.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 상품 후기(5-23 ◆): 구매확정한 것만 하나, 남의 주문 안 됨, 고치기·지우기, 관리자가 숨기면 상품 화면에서 빠짐. 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReviewFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReviewService reviews;

    final LocalDateTime now = LocalDateTime.now().withNano(0);

    /** 주어진 세션으로 요청을 보내는 도우미(JSON이 있으면 본문에 담음) */
    ResultActions call(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    /** 주어진 아이디로 손님 로그인한 세션을 돌려줌 */
    MockHttpSession login(String id) throws Exception {
        var s = new MockHttpSession();
        call(s, post("/api/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        return s;
    }

    /** 시험 상품을 만들어 그 손님 세션으로 하나 주문하고 {상품 번호, 주문 번호, 주문상품 번호}를 돌려줌 */
    long[] orderOne(MockHttpSession s) throws Exception {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?, '후기시험', 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZR" + System.nanoTime() % 1000000, now.minusDays(1));
        long p = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,30000,'NONE')", p, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", p, "ZRV" + p);
        long v = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String placed = call(s, post("/api/orders"), "{\"orderRequestKey\":\"" + UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"CARD\","
                + "\"items\":[{\"productVariantId\":" + v + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        long item = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
        return new long[] {p, orderId, item};
    }

    /** 별점과 내용으로 후기 요청 JSON 글을 만들어 돌려줌 */
    String review(int rating, String text) {
        return "{\"rating\":" + rating + ",\"content\":\"" + text + "\"}";
    }

    /** 후기는 구매확정한 상품에만 하나 쓸 수 있고(별점·글 길이·남의 주문·중복 검사), 상품 화면에 가린 아이디로 보이며 고치기·지우기는 본인만 되어야 함 */
    @Test
    void 구매확정한_상품에만_하나_쓰고_상품화면에_가린_아이디로_보임() throws Exception {
        var me = login("user01");
        long[] o = orderOne(me);
        String url = "/api/orders/" + o[1] + "/items/" + o[2] + "/review";
        call(me, post(url), review(5, "좋아요 정말 좋아요 추천")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_REVIEWABLE"));
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CONFIRMED' WHERE order_item_id = ?", o[2]);
        call(me, post(url), review(6, "좋아요 정말 좋아요 추천")).andExpect(jsonPath("$.code").value("INVALID_RATING"));
        call(me, post(url), review(5, "짧음")).andExpect(jsonPath("$.code").value("INVALID_REVIEW_CONTENT"));
        call(login("user05"), post(url), review(5, "남의 주문에 쓰려는 후기")).andExpect(status().isNotFound());
        String w = call(me, post(url), review(4, "핏이 좋고 따뜻해요. 추천합니다")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(w, "$.reviewId")).longValue();
        call(me, post(url), review(5, "한 번 더 쓰려는 후기입니다")).andExpect(jsonPath("$.code").value("ALREADY_REVIEWED"));

        call(new MockHttpSession(), get("/api/products/" + o[0] + "/reviews"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.average").value(4.0))
                .andExpect(jsonPath("$.rows[0].writer").value("use***")).andExpect(jsonPath("$.rows[0].colorName").exists());

        call(me, put("/api/members/me/reviews/" + id), review(2, "다시 입어 보니 보풀이 생겨요")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT review_edited_at IS NOT NULL FROM product_review WHERE product_review_id = ?", Boolean.class, id)).isTrue();
        call(me, get("/api/orders/" + o[1] + "/reviews"), null).andExpect(jsonPath("$[0].rating").value(2));
        call(login("user05"), delete("/api/members/me/reviews/" + id), null).andExpect(status().isNotFound());   // 남의 후기
        call(me, delete("/api/members/me/reviews/" + id), null).andExpect(status().isOk());
        call(new MockHttpSession(), get("/api/products/" + o[0] + "/reviews"), null).andExpect(jsonPath("$.count").value(0));
    }

    /** 관리자가 후기를 숨길 때는 사유가 필요하고, 숨기면 상품 화면에서 빠졌다가 다시 보이게 하면 돌아와야 함. 아이디 가리기도 확인 */
    @Test
    void 관리자가_숨기면_상품화면에서_빠지고_사유가_필요함() throws Exception {
        var me = login("user01");
        long[] o = orderOne(me);
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CONFIRMED' WHERE order_item_id = ?", o[2]);
        String w = call(me, post("/api/orders/" + o[1] + "/items/" + o[2] + "/review"), review(1, "광고 링크가 들어간 후기 글")).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(w, "$.reviewId")).longValue();
        assertThat(code(() -> reviews.hide(id, true, " ", 1))).isEqualTo("REASON_REQUIRED");
        reviews.hide(id, true, "광고", 1);
        call(new MockHttpSession(), get("/api/products/" + o[0] + "/reviews"), null).andExpect(jsonPath("$.count").value(0));
        assertThat(reviews.adminList("HIDDEN", o[0], 1).get("total")).isEqualTo(1);
        reviews.hide(id, false, null, 1);
        call(new MockHttpSession(), get("/api/products/" + o[0] + "/reviews"), null).andExpect(jsonPath("$.count").value(1));
        assertThat(ReviewService.mask("ab")).isEqualTo("ab***");
        assertThat(ReviewService.mask(null)).isEqualTo("회원");
    }

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 문제없으면 null을 돌려주는 도우미 */
    static String code(Runnable r) {
        try {
            r.run();
            return null;
        } catch (com.shoppingmall.common.web.ApiException e) {
            return e.getCode();
        }
    }
}
