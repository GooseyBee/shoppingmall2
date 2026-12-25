package com.shoppingmall.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.LocalDateTime;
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

/**
 * 관리자 전시 시험(5-10). 관리자로 로그인해 API를 부른다. @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DisplayAdminFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    MockHttpSession admin;
    long adminId;
    int seq;

    /** role: 1 전체 관리, 2 상품(상품·전시·재고), 3 상담 */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        adminId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        admin = new MockHttpSession();
        call(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(body(call(get("/api/admin/auth/two-factor/setup"), null)), "$.secret");
        call(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 관리자 세션으로 요청을 보내고, 세션이 새로 바뀌었으면 그것으로 갈아 끼운다. json이 있으면 본문으로 붙인다. */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 응답 본문을 글자로 꺼낸다. */
    static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    /** 판매 준비(READY) 상태의 시험 상품을 넣고 상품 번호를 돌려준다. */
    long product() {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, notice_type_code, manufacture_company_name, "
                + "manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?, '전시시험', 'READY', 'CLOTHING', '시험', 'KR', '손세탁', '202601')",
                "ZD" + (++seq) + System.nanoTime() % 100000);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 관리자 API로 전시 그룹(카테고리·기획전)을 만들고 그 번호를 돌려준다. */
    long group(String json) throws Exception {
        return ((Number) JsonPath.read(body(call(post("/api/admin/display-groups"), json).andExpect(status().isCreated())), "$.displayGroupId")).longValue();
    }

    /** 전시 그룹 한 줄을 읽어 온다. */
    Map<String, Object> row(long groupId) {
        return jdbc.queryForMap("SELECT * FROM display_group WHERE display_group_id = ?", groupId);
    }

    /**
     * 카테고리는 3단계까지, 기획전은 맨 위에만 만들고, 유형은 못 바꾸며, 상위는 3단계 안에서만 옮겨지는지 검사한다.
     * 순서 바꾸기와 아래가 있으면 못 지우는 것도 본다.
     */
    @Test
    void 카테고리는_3단계까지_기획전은_맨위만_유형은_못바꾸고_상위는_3단계안에서_옮김() throws Exception {
        admin("disp01", 2);
        long a = group("{\"displayGroupName\":\"시험A\",\"displayTypeCode\":\"CAT\"}");
        long b = group("{\"displayGroupName\":\"시험B\",\"displayTypeCode\":\"CAT\",\"parentDisplayGroupId\":" + a + "}");
        long c = group("{\"displayGroupName\":\"시험C\",\"displayTypeCode\":\"CAT\",\"parentDisplayGroupId\":" + b + "}");
        assertThat(row(c).get("created_by")).isEqualTo(adminId);
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"시험D\",\"displayTypeCode\":\"CAT\",\"parentDisplayGroupId\":" + c + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_DEEP"));
        // 기획전: 맨 위만, 기간은 기획전만
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"기획\",\"displayTypeCode\":\"EXH\",\"parentDisplayGroupId\":" + a + "}")
                .andExpect(jsonPath("$.code").value("EXHIBITION_TOP_ONLY"));
        long e = group("{\"displayGroupName\":\"시험기획\",\"displayTypeCode\":\"EXH\",\"displayStartAt\":\"2026-12-01T00:00:00\",\"displayEndAt\":\"2026-12-31T00:00:00\"}");
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"x\",\"displayTypeCode\":\"CAT\",\"parentDisplayGroupId\":" + e + "}")
                .andExpect(jsonPath("$.code").value("PARENT_NOT_CATEGORY"));
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"x\",\"displayTypeCode\":\"CAT\",\"displayStartAt\":\"2026-12-01T00:00:00\"}")
                .andExpect(jsonPath("$.code").value("CATEGORY_NO_PERIOD"));
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"x\",\"displayTypeCode\":\"EXH\",\"displayStartAt\":\"2026-12-31T00:00:00\",\"displayEndAt\":\"2026-12-01T00:00:00\"}")
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
        call(put("/api/admin/display-groups/" + e), "{\"displayGroupName\":\"시험기획\",\"displayTypeCode\":\"CAT\"}")
                .andExpect(jsonPath("$.code").value("TYPE_NOT_CHANGEABLE"));

        // 옮기기: B(아래 C 있음)를 OUTERWEAR(2) 아래 DOWN JACKET(15) 밑으로 → 4단계라 거절. 자기 아래로도 거절. OUTERWEAR 아래로는 됨(예시 분류 V37)
        call(put("/api/admin/display-groups/" + b), "{\"displayGroupName\":\"시험B\",\"parentDisplayGroupId\":15}")
                .andExpect(jsonPath("$.code").value("TOO_DEEP"));
        call(put("/api/admin/display-groups/" + a), "{\"displayGroupName\":\"시험A\",\"parentDisplayGroupId\":" + c + "}")
                .andExpect(jsonPath("$.code").value("CYCLE"));
        call(put("/api/admin/display-groups/" + b), "{\"displayGroupName\":\"시험B2\",\"parentDisplayGroupId\":2}").andExpect(status().isOk());
        assertThat(row(b)).containsEntry("parent_display_group_id", 2L).containsEntry("display_group_name", "시험B2").containsEntry("updated_by", adminId);

        // 순서: 맨 위 카테고리 중 A를 한 칸 위로
        var tops = jdbc.queryForList("SELECT display_group_id FROM display_group WHERE parent_display_group_id IS NULL AND display_type_code = 'CAT' "
                + "ORDER BY sort_sequence, display_group_id", Long.class);
        call(post("/api/admin/display-groups/" + a + "/move"), "{\"direction\":-1}").andExpect(status().isOk());
        var after = jdbc.queryForList("SELECT display_group_id FROM display_group WHERE parent_display_group_id IS NULL AND display_type_code = 'CAT' "
                + "ORDER BY sort_sequence, display_group_id", Long.class);
        assertThat(after.indexOf(a)).isEqualTo(tops.indexOf(a) - 1);

        // 지우기: 아래가 있으면 거절, 없으면 지움
        call(delete("/api/admin/display-groups/" + b), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HAS_CHILDREN"));
        call(delete("/api/admin/display-groups/" + c), null).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM display_group WHERE display_group_id = ?", Integer.class, c)).isZero();
    }

    /**
     * 상품을 여러 곳에 진열하고 순서를 바꿀 수 있으며, 대표 카테고리인 진열은 뺄 수 없는지 검사한다.
     * 대표 카테고리는 진열된 카테고리만 되고, 손님 상세 경로에 그대로 보이는지도 본다.
     */
    @Test
    void 상품을_여러곳에_진열하고_순서를_바꾸고_대표카테고리인_진열은_못뺌() throws Exception {
        admin("disp02", 2);
        long p1 = product(), p2 = product(), p3 = product();
        long cat = group("{\"displayGroupName\":\"진열시험\",\"displayTypeCode\":\"CAT\",\"parentDisplayGroupId\":20}");
        for (long p : new long[] {p1, p2, p3}) call(post("/api/admin/display-groups/" + cat + "/products"), "{\"productId\":" + p + "}").andExpect(status().isOk());
        call(post("/api/admin/display-groups/" + cat + "/products"), "{\"productId\":" + p1 + "}").andExpect(status().isOk());   // 두 번 넣어도 1줄
        call(post("/api/admin/display-groups/20/products"), "{\"productId\":" + p1 + "}").andExpect(status().isOk());   // 1단계 BOTTOMS에도(★5, 예시 분류 V37)
        call(post("/api/admin/display-groups/49/products"), "{\"productId\":" + p1 + "}").andExpect(status().isOk());   // 기획전에도(D8, 예시 49 NEW ARRIVALS, V39)
        call(get("/api/admin/display-groups/" + cat + "/products"), null)
                .andExpect(jsonPath("$.length()").value(3)).andExpect(jsonPath("$[0].product_id").value(p1)).andExpect(jsonPath("$[2].display_sequence").value(3));

        call(put("/api/admin/display-groups/" + cat + "/products/order"), "{\"productIds\":[" + p3 + "," + p1 + "]}")
                .andExpect(jsonPath("$.code").value("LIST_CHANGED"));
        call(put("/api/admin/display-groups/" + cat + "/products/order"), "{\"productIds\":[" + p3 + "," + p1 + "," + p2 + "]}").andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT product_id FROM display_product WHERE display_group_id = ? ORDER BY display_sequence", Long.class, cat))
                .containsExactly(p3, p1, p2);

        // 대표 카테고리: 진열된 카테고리만(기획전·진열 안 된 곳은 거절)
        call(put("/api/admin/products/" + p1 + "/representative-category"), "{\"displayGroupId\":49}")
                .andExpect(jsonPath("$.code").value("NOT_DISPLAYED_CATEGORY"));
        call(put("/api/admin/products/" + p1 + "/representative-category"), "{\"displayGroupId\":2}")
                .andExpect(jsonPath("$.code").value("NOT_DISPLAYED_CATEGORY"));
        call(put("/api/admin/products/" + p1 + "/representative-category"), "{\"displayGroupId\":" + cat + "}").andExpect(status().isOk());
        call(get("/api/admin/products/" + p1 + "/display"), null)
                .andExpect(jsonPath("$.representativeDisplayGroupId").value(cat)).andExpect(jsonPath("$.groups.length()").value(3));

        // 손님 상세 경로: 홈 > BOTTOMS > 진열시험(대표 카테고리, 예시 분류 V37)
        jdbc.update("UPDATE product SET sale_status_code = 'ON_SALE', sale_start_at = NOW() - INTERVAL 1 DAY WHERE product_id = ?", p1);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?, NOW() - INTERVAL 1 DAY, 30000, 'NONE')", p1);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 3)", p1, "ZDV" + p1);
        String detail = body(mvc.perform(get("/api/products/" + p1)));
        assertThat((java.util.List<String>) JsonPath.read(detail, "$.path[*].displayGroupName")).containsExactly("BOTTOMS", "진열시험");

        // 대표 카테고리인 진열은 못 뺌(★2), 다른 곳은 빠지고 순서가 다시 매겨짐
        call(delete("/api/admin/display-groups/" + cat + "/products/" + p1), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IS_REPRESENTATIVE"));
        call(delete("/api/admin/display-groups/" + cat + "/products/" + p3), null).andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT display_sequence FROM display_product WHERE display_group_id = ? ORDER BY display_sequence", Integer.class, cat))
                .containsExactly(1, 2);
        call(delete("/api/admin/display-groups/" + cat), null).andExpect(jsonPath("$.code").value("HAS_PRODUCTS"));
    }

    /** 함께 스타일링(상품 연결)은 한 방향으로 순서대로 저장하고, 자기 자신·중복 연결은 거절하는지 검사한다. */
    @Test
    void 함께_스타일링은_한방향으로_순서대로_저장하고_자기자신과_중복은_거절() throws Exception {
        admin("disp03", 2);
        long p1 = product(), p2 = product(), p3 = product();
        call(put("/api/admin/products/" + p1 + "/links"), "[{\"linkedProductId\":" + p3 + "},{\"linkedProductId\":" + p2 + ",\"productLinkTypeCode\":\"STYLING\"}]")
                .andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT linked_product_id FROM product_link WHERE product_id = ? ORDER BY link_sequence", Long.class, p1))
                .containsExactly(p3, p2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_link WHERE product_id = ?", Integer.class, p2)).isZero();   // 한 방향
        call(get("/api/admin/products/" + p1 + "/display"), null).andExpect(jsonPath("$.links[0].linked_product_id").value(p3));
        call(put("/api/admin/products/" + p1 + "/links"), "[]").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_link WHERE product_id = ?", Integer.class, p1)).isZero();
        call(put("/api/admin/products/" + p1 + "/links"), "[{\"linkedProductId\":" + p2 + ",\"productLinkTypeCode\":\"SERIES\"}]")
                .andExpect(status().isBadRequest());
        call(put("/api/admin/products/" + p1 + "/links"), "[{\"linkedProductId\":" + p1 + "}]").andExpect(jsonPath("$.code").value("LINK_SELF"));
        call(put("/api/admin/products/" + p1 + "/links"), "[{\"linkedProductId\":" + p2 + "},{\"linkedProductId\":" + p2 + "}]")
                .andExpect(jsonPath("$.code").value("DUPLICATE_LINK"));
    }

    /** 전시 권한이 없는 관리자(상담 역할)는 전시 그룹을 보거나 만들 수 없는지 검사한다. */
    @Test
    void 전시_권한이_없으면_못함() throws Exception {
        admin("disp04", 3);
        call(get("/api/admin/display-groups"), null).andExpect(status().isForbidden());
        call(post("/api/admin/display-groups"), "{\"displayGroupName\":\"x\",\"displayTypeCode\":\"CAT\"}").andExpect(status().isForbidden());
    }
}
