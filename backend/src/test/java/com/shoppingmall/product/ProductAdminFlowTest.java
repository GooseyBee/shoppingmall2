package com.shoppingmall.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;
import com.shoppingmall.product.service.SaleStatusAutoChanger;

/**
 * 관리자 상품 등록 시험(5-9). 관리자로 로그인해 API를 부른다. @Transactional이라 끝나면 모두 되돌린다(올린 이미지 파일은 남음).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductAdminFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired SaleStatusAutoChanger autoChanger;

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

    /** 관리자 세션으로 요청을 보내고(JSON이 있으면 본문에 담음), 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 응답 본문 글을 꺼내 돌려줌 */
    static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    /** 겹치지 않는 시험용 상품코드(ZT로 시작)를 만들어 돌려줌 */
    String code() {
        return "ZT" + (++seq) + System.nanoTime() % 100000;
    }

    /** 상품코드와 덧붙일 JSON 칸으로 관리자 상품 등록 API를 불러(201이어야 함) 상품 번호를 돌려줌 */
    long create(String code, String extra) throws Exception {
        String json = "{\"productCode\":\"" + code + "\",\"productName\":\"관리자시험 자켓\"" + extra + "}";
        return ((Number) JsonPath.read(body(call(post("/api/admin/products"), json).andExpect(status().isCreated())), "$.productId")).longValue();
    }

    static final String CLOTHING = ",\"noticeTypeCode\":\"CLOTHING\",\"manufactureCompanyName\":\"시험제조\",\"manufactureCountryCode\":\"KR\","
            + "\"manufactureYearMonth\":\"202601\",\"washingMethodContent\":\"손세탁\"";

    /** 판매에 필요한 것을 모두 채운 의류 상품 */
    long ready() throws Exception {
        long id = create(code(), CLOTHING);
        call(post("/api/admin/products/" + id + "/variants"), "{\"colorCodes\":[\"BK\"],\"sizeCodes\":[\"M\"]}").andExpect(status().isOk());
        call(put("/api/admin/products/" + id + "/images"), "[{\"imageUrl\":\"/images/product/a.jpg\"}]").andExpect(status().isOk());
        call(put("/api/admin/products/" + id + "/materials"), "[{\"materialPartCode\":\"OUTER\",\"fiberCode\":\"CTN\",\"materialRate\":100}]").andExpect(status().isOk());
        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":59000}").andExpect(status().isOk());
        return id;
    }

    /** 상품의 지금 판매상태 코드를 돌려줌 */
    String saleStatus(long id) {
        return jdbc.queryForObject("SELECT sale_status_code FROM product WHERE product_id = ?", String.class, id);
    }

    /** 상품의 판매상태를 바꾸는 요청을 보냄(판매 시작 시각을 주면 함께 보냄) */
    ResultActions changeStatus(long id, String to, LocalDateTime start) throws Exception {
        return call(post("/api/admin/products/" + id + "/status"), "{\"saleStatusCode\":\"" + to + "\"" + (start == null ? "" : ",\"saleStartAt\":\"" + start + "\"") + "}");
    }

    // ───────── 상품 ─────────

    /** 상품 동영상(D311): 상품마다 1개, 비우면 없음. 상세와 목록에 따로 나오고 이미지 줄에는 섞이지 않음 */
    @Test
    void 동영상_주소는_상품_칸에_저장되고_상세에_나옴() throws Exception {
        admin("tvideo", 2);
        long id = ready();
        changeStatus(id, "ON_SALE", null).andExpect(status().isOk());
        String base = "{\"productName\":\"관리자시험 자켓\"" + CLOTHING;
        call(put("/api/admin/products/" + id), base + ",\"productVideoUrl\":\" /images/product/a.mp4 \"}").andExpect(status().isOk());
        call(get("/api/admin/products/" + id), null).andExpect(jsonPath("$.product_video_url").value("/images/product/a.mp4"));
        mvc.perform(get("/api/products/" + id)).andExpect(jsonPath("$.videoUrl").value("/images/product/a.mp4"))
                .andExpect(jsonPath("$.images.length()").value(1));
        for (String bad : new String[]{"javascript:alert(1)", "//evil.example/a.mp4", "http://a.example/a.mp4", "/a b.mp4", "/" + "a".repeat(500)})
            call(put("/api/admin/products/" + id), base + ",\"productVideoUrl\":\"" + bad + "\"}").andExpect(jsonPath("$.code").value("INVALID_VIDEO_URL"));
        call(put("/api/admin/products/" + id), base + "}").andExpect(status().isOk());
        mvc.perform(get("/api/products/" + id)).andExpect(jsonPath("$.videoUrl").value(org.hamcrest.Matchers.nullValue()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_image WHERE image_url LIKE '%.mp4'", Integer.class)).isZero();
    }


    /** 상품을 등록하면 준비중이 되고 작업자와 함께 이력이 남으며, 상품코드 중복·소문자, 수입자 누락, 잘못된 제조연월은 막고 지우는 API는 없어야 함 */
    @Test
    void 등록하면_준비중이고_이력이_남으며_상품코드는_대문자숫자_중복불가() throws Exception {
        admin("tpa1", 2);
        String c = code();
        long id = create(c, "");
        assertThat(saleStatus(id)).isEqualTo("READY");
        var h = jdbc.queryForMap("SELECT * FROM sale_status_history WHERE product_id = ?", id);
        assertThat(h.get("previous_sale_status_code")).isNull();
        assertThat(h.get("changed_sale_status_code")).isEqualTo("READY");
        assertThat(((Number) h.get("worker_id")).longValue()).isEqualTo(adminId);
        assertThat(((Number) jdbc.queryForObject("SELECT created_by FROM product WHERE product_id = ?", Long.class, id)).longValue()).isEqualTo(adminId);

        call(post("/api/admin/products"), "{\"productCode\":\"" + c + "\",\"productName\":\"같은코드\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PRODUCT_CODE"));
        call(post("/api/admin/products"), "{\"productCode\":\"abc-1\",\"productName\":\"소문자\"}").andExpect(jsonPath("$.code").value("INVALID_PRODUCT_CODE"));
        // 수입품은 수입자 필수, 국내 제조품은 비움(D54·D59)
        call(post("/api/admin/products"), "{\"productCode\":\"" + code() + "\",\"productName\":\"수입\",\"manufactureCountryCode\":\"CN\"}")
                .andExpect(jsonPath("$.code").value("INVALID_IMPORTER"));
        call(post("/api/admin/products"), "{\"productCode\":\"" + code() + "\",\"productName\":\"연월\",\"manufactureYearMonth\":\"202613\"}")
                .andExpect(jsonPath("$.code").value("INVALID_YEAR_MONTH"));
        // 상품은 지우는 API가 없음(D33)
        call(delete("/api/admin/products/" + id), null).andExpect(status().is4xxClientError());
    }

    /** 판매중으로 바꾸려면 고시·가격·단품·대표 이미지가 모두 있어야 하고, 판매 중에는 고시·대표 이미지·소재를 비울 수 없어야 함 */
    @Test
    void 판매중으로_바꾸려면_고시_가격_단품_대표이미지가_모두_있어야함() throws Exception {
        admin("tpa2", 2);
        long id = create(code(), "");
        String miss = JsonPath.read(body(changeStatus(id, "ON_SALE", null).andExpect(status().isConflict())), "$.message");
        assertThat(miss).contains("고시 유형", "제조회사", "제조국", "가격", "단품", "대표 이미지");

        long ok = ready();
        changeStatus(ok, "ON_SALE", null).andExpect(status().isOk());
        var p = jdbc.queryForMap("SELECT * FROM product WHERE product_id = ?", ok);
        assertThat(p.get("sale_status_code")).isEqualTo("ON_SALE");
        assertThat(p.get("sale_start_at")).isNotNull();
        assertThat(jdbc.queryForList("SELECT CONCAT(COALESCE(previous_sale_status_code,'-'),'>',changed_sale_status_code) FROM sale_status_history "
                + "WHERE product_id = ? ORDER BY sale_status_changed_at", String.class, ok)).containsExactly("->READY", "READY>ON_SALE");

        // 판매 중에는 고시를 비울 수 없고, 마지막 가격·대표 이미지·소재도 빼지 못함
        call(put("/api/admin/products/" + ok), "{\"productName\":\"이름만\"}").andExpect(jsonPath("$.code").value("NOT_READY_FOR_SALE"));
        call(put("/api/admin/products/" + ok + "/images"), "[]").andExpect(jsonPath("$.code").value("NOT_READY_FOR_SALE"));
        call(put("/api/admin/products/" + ok), "{\"productName\":\"이름 고침\"" + CLOTHING + "}").andExpect(status().isOk());
        // 시험은 바깥 트랜잭션 하나라 실패한 요청의 변경이 남음(서버에서는 되돌려짐). 그래서 맨 끝에 둠
        call(put("/api/admin/products/" + ok + "/materials"), "[]").andExpect(jsonPath("$.code").value("NOT_READY_FOR_SALE"));
    }

    /** 가방은 종류·소재 고시가 있어야 판매되고, 의류 소재는 고시가 아니라 소재 표에 적으며(부위별 합 100), 실측 길이는 소수 한 자리까지여야 함 */
    @Test
    void 가방은_종류와_소재_고시가_필요하고_의류의_소재는_고시에_적지_않음() throws Exception {
        admin("tpa3", 2);
        long bag = create(code(), ",\"noticeTypeCode\":\"BAG\",\"manufactureCompanyName\":\"가방제조\",\"manufactureCountryCode\":\"KR\",\"washingMethodContent\":\"물 피하기\"");
        call(post("/api/admin/products/" + bag + "/variants"), "{\"colorCodes\":[\"BK\"],\"sizeCodes\":[\"M\"]}").andExpect(status().isOk());
        call(put("/api/admin/products/" + bag + "/images"), "[{\"imageUrl\":\"/images/product/b.jpg\"}]").andExpect(status().isOk());
        call(post("/api/admin/products/" + bag + "/prices"), "{\"normalPrice\":89000}").andExpect(status().isOk());
        assertThat((String) JsonPath.read(body(changeStatus(bag, "ON_SALE", null)), "$.message")).contains("종류", "소재").doesNotContain("소재 구성");
        call(put("/api/admin/products/" + bag + "/notices"), "[{\"noticeItemCode\":\"KIND\",\"noticeContent\":\"숄더백\"},{\"noticeItemCode\":\"MATERIAL\",\"noticeContent\":\"소가죽\"}]")
                .andExpect(status().isOk());
        changeStatus(bag, "ON_SALE", null).andExpect(status().isOk());

        long cloth = create(code(), CLOTHING);
        call(put("/api/admin/products/" + cloth + "/notices"), "[{\"noticeItemCode\":\"MATERIAL\",\"noticeContent\":\"면 100%\"}]")
                .andExpect(jsonPath("$.code").value("NOTICE_IN_OTHER_TABLE"));
        // 소재는 부위별 합 100
        call(put("/api/admin/products/" + cloth + "/materials"), "[{\"materialPartCode\":\"OUTER\",\"fiberCode\":\"CTN\",\"materialRate\":60},"
                + "{\"materialPartCode\":\"OUTER\",\"fiberCode\":\"PES\",\"materialRate\":30}]").andExpect(jsonPath("$.code").value("MATERIAL_RATE_SUM"));
        call(put("/api/admin/products/" + cloth + "/materials"), "[{\"materialPartCode\":\"OUTER\",\"fiberCode\":\"CTN\",\"materialRate\":60},"
                + "{\"materialPartCode\":\"OUTER\",\"fiberCode\":\"PES\",\"materialRate\":40},{\"materialPartCode\":\"LINING\",\"fiberCode\":\"PES\",\"materialRate\":100}]")
                .andExpect(status().isOk());
        call(put("/api/admin/products/" + cloth + "/measurements"), "[{\"sizeCode\":\"M\",\"measurementPartCode\":\"TOTAL\",\"measurementLength\":72.5}]")
                .andExpect(status().isOk());
        call(put("/api/admin/products/" + cloth + "/measurements"), "[{\"sizeCode\":\"M\",\"measurementPartCode\":\"TOTAL\",\"measurementLength\":72.55}]")
                .andExpect(jsonPath("$.code").value("INVALID_LENGTH"));
    }

    /** 기능성·KC 인증 해당여부를 켜면 그 고시 줄이 꼭 있어야 하고, 해당하지 않는 굽높이 줄은 두지 않아야 판매중으로 바뀜(조건 275, D294) */
    @Test
    void 고시_해당여부를_켜면_그_고시줄이_꼭_있고_끄면_두지_않음() throws Exception {
        admin("tpa9", 2);
        long id = ready();
        String flags = ",\"functionalProduct\":true,\"kcCertificationTarget\":true";
        call(put("/api/admin/products/" + id), "{\"productName\":\"기능성 자켓\"" + CLOTHING + flags + "}").andExpect(status().isOk());   // 준비중이면 저장은 됨
        var p = jdbc.queryForMap("SELECT is_heeled_women_shoes, is_functional_product, is_kc_certification_target FROM product WHERE product_id = ?", id);
        assertThat(p).containsEntry("is_heeled_women_shoes", false).containsEntry("is_functional_product", true).containsEntry("is_kc_certification_target", true);
        // 판매중으로 바꿀 때 검사(조건 275, D294)
        assertThat((String) JsonPath.read(body(changeStatus(id, "ON_SALE", null).andExpect(status().isConflict())), "$.message"))
                .contains("기능성", "인증").doesNotContain("굽높이");
        call(put("/api/admin/products/" + id + "/notices"), "[{\"noticeItemCode\":\"FUNCTIONAL\",\"noticeContent\":\"방수 시험성적서 보유\"},"
                + "{\"noticeItemCode\":\"CERTIFICATION\",\"noticeContent\":\"KC 마크, 안전확인 신고번호 EX-1\"},"
                + "{\"noticeItemCode\":\"HEEL_HEIGHT\",\"noticeContent\":\"3cm\"}]").andExpect(status().isOk());
        assertThat((String) JsonPath.read(body(changeStatus(id, "ON_SALE", null).andExpect(status().isConflict())), "$.message"))
                .contains("굽높이 줄 빼기");   // 굽 사용 여성화가 아니면 그 줄을 두지 않음
        call(put("/api/admin/products/" + id + "/notices"), "[{\"noticeItemCode\":\"FUNCTIONAL\",\"noticeContent\":\"방수 시험성적서 보유\"},"
                + "{\"noticeItemCode\":\"CERTIFICATION\",\"noticeContent\":\"KC 마크, 안전확인 신고번호 EX-1\"}]").andExpect(status().isOk());
        changeStatus(id, "ON_SALE", null).andExpect(status().isOk());
        // 판매 중에는 해당여부를 끄면 남은 줄 때문에 막힘
        call(put("/api/admin/products/" + id), "{\"productName\":\"기능성 자켓\"" + CLOTHING + ",\"kcCertificationTarget\":true}")
                .andExpect(jsonPath("$.code").value("NOT_READY_FOR_SALE"));
    }

    /** 반송도착(DLV_BACK) 재고변동은 창고 개수만 늘고 묶인 개수는 바뀌지 않아야 함(묶인 개수를 바꾸면 DB 검사에 걸림, D298·조건 242) */
    @Test
    void 반송도착_재고변동은_창고만_늘고_묶인개수는_그대로() {
        // D298, 조건 242: DLV_BACK = 창고 +, 묶인 0
        assertThat(jdbc.queryForObject("SELECT code_name FROM code WHERE code_group_code = 'STCK_CHG_RSN' AND code = 'DLV_BACK'", String.class)).isEqualTo("반송도착");
        jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, stock_changed_at) "
                + "VALUES (1, 1, 0, 'DLV_BACK', NOW())");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, "
                + "stock_change_reason_code, stock_changed_at) VALUES (1, 1, 1, 'DLV_BACK', NOW())")).hasMessageContaining("ck_stock_change_history_sign");
    }

    /** 판매예약은 미래 시각만 되고 그 시각이 되면 자동으로 판매중이 되며, 허용되지 않는 상태 바꾸기와 종료 시각이 지난 재판매는 막아야 함 */
    @Test
    void 판매예약은_미래만_되고_그때_자동으로_판매중() throws Exception {
        admin("tpa4", 2);
        long id = ready();
        changeStatus(id, "READY", LocalDateTime.now().minusMinutes(5)).andExpect(jsonPath("$.code").value("INVALID_SALE_START"));
        LocalDateTime start = LocalDateTime.now().plusDays(1).truncatedTo(ChronoUnit.MINUTES);
        changeStatus(id, "READY", start).andExpect(status().isOk());
        assertThat(saleStatus(id)).isEqualTo("READY");
        assertThat(jdbc.queryForObject("SELECT sale_start_at FROM product WHERE product_id = ?", LocalDateTime.class, id)).isEqualTo(start);
        // 예약 시각이 되면 자동 전환(D61). 시험에서는 시각을 앞당겨 봄
        jdbc.update("UPDATE product SET sale_start_at = NOW() - INTERVAL 1 MINUTE WHERE product_id = ?", id);
        autoChanger.run();
        assertThat(saleStatus(id)).isEqualTo("ON_SALE");
        // 준비중으로 되돌리기·판매종료 지난 상품 다시 열기는 안 됨
        changeStatus(id, "READY", null).andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
        changeStatus(id, "END", null).andExpect(status().isOk());
        jdbc.update("UPDATE product SET sale_end_at = NOW() - INTERVAL 10 SECOND WHERE product_id = ?", id);   // 시작(1분 전)보다 뒤, 지금보다 앞
        changeStatus(id, "ON_SALE", null).andExpect(jsonPath("$.code").value("SALE_END_PASSED"));
        jdbc.update("UPDATE product SET sale_end_at = NULL WHERE product_id = ?", id);
        changeStatus(id, "ON_SALE", null).andExpect(status().isOk());   // D62 재판매
        changeStatus(id, "PAUSE", null).andExpect(status().isOk());
        changeStatus(id, "PAUSE", null).andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));

        long fresh = create(code(), "");
        changeStatus(fresh, "END", null).andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));
    }

    // ───────── 단품·입고 ─────────

    /** 색상·사이즈를 고르면 조합마다 단품이 생기고(이미 있는 조합은 건너뜀), 입고는 재고 기록으로 남으며, 단품 판매중지와 이미지 색·단품 지우기 규칙을 지켜야 함 */
    @Test
    void 색상과_사이즈를_고르면_조합마다_단품이_생기고_입고는_재고기록으로_남음() throws Exception {
        admin("tpa5", 2);
        String c = code();
        long id = create(c, "");
        call(post("/api/admin/products/" + id + "/variants"), "{\"colorCodes\":[\"BK\",\"WH\"],\"sizeCodes\":[\"M\"],\"stockAlertQuantity\":3}")
                .andExpect(jsonPath("$.productVariantIds.length()").value(2));
        call(post("/api/admin/products/" + id + "/variants"), "{\"colorCodes\":[\"BK\"],\"sizeCodes\":[\"M\"]}")
                .andExpect(jsonPath("$.productVariantIds.length()").value(0));   // 이미 있는 조합은 건너뜀
        assertThat(jdbc.queryForList("SELECT product_variant_code FROM product_variant WHERE product_id = ? ORDER BY product_variant_id", String.class, id))
                .containsExactly(c + "BKM", c + "WHM");   // D39
        call(post("/api/admin/products/" + id + "/variants"), "{\"colorCodes\":[\"없는색\"],\"sizeCodes\":[\"M\"]}").andExpect(jsonPath("$.code").value("INVALID_CODE"));

        long bk = jdbc.queryForObject("SELECT product_variant_id FROM product_variant WHERE product_id = ? AND color_code = 'BK'", Long.class, id);
        call(post("/api/admin/product-variants/" + bk + "/stock-in"), "{\"quantity\":12}").andExpect(status().isOk());
        call(post("/api/admin/product-variants/" + bk + "/stock-in"), "{\"quantity\":0}").andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
        assertThat(jdbc.queryForObject("SELECT stock_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, bk)).isEqualTo(12);
        // 단품 판매중지(조건 274, D293): 이력 없이 수정사용자·수정일시
        call(put("/api/admin/product-variants/" + bk + "/sale-stopped"), "{\"saleStopped\":true}").andExpect(status().isOk());
        var sv = jdbc.queryForMap("SELECT is_variant_sale_stopped, updated_by FROM product_variant WHERE product_variant_id = ?", bk);
        assertThat(sv.get("is_variant_sale_stopped")).isEqualTo(true);
        assertThat(sv.get("updated_by")).isNotNull();
        call(put("/api/admin/product-variants/" + bk + "/sale-stopped"), "{}").andExpect(jsonPath("$.code").value("INVALID_SALE_STOPPED"));
        call(put("/api/admin/product-variants/" + bk + "/sale-stopped"), "{\"saleStopped\":false}").andExpect(status().isOk());
        var h = jdbc.queryForMap("SELECT * FROM stock_change_history WHERE product_variant_id = ?", bk);
        assertThat(h.get("stock_change_reason_code")).isEqualTo("IN");
        assertThat(((Number) h.get("stock_change_quantity")).intValue()).isEqualTo(12);
        assertThat(((Number) h.get("worker_id")).longValue()).isEqualTo(adminId);

        // 이미지 색은 단품에 있는 색만, 그 색의 마지막 단품은 이미지가 있으면 못 지움, 재고 기록이 있으면 못 지움
        call(put("/api/admin/products/" + id + "/images"), "[{\"imageUrl\":\"/images/product/x.jpg\",\"colorCode\":\"NV\"}]").andExpect(jsonPath("$.code").value("INVALID_IMAGE_COLOR"));
        call(put("/api/admin/products/" + id + "/images"), "[{\"imageUrl\":\"/images/product/x.jpg\"},{\"imageUrl\":\"/images/product/y.jpg\",\"colorCode\":\"WH\"}]").andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT CONCAT(image_sequence,':',image_url) FROM product_image WHERE product_id = ? ORDER BY image_sequence", String.class, id))
                .containsExactly("1:/images/product/x.jpg", "2:/images/product/y.jpg");
        long wh = jdbc.queryForObject("SELECT product_variant_id FROM product_variant WHERE product_id = ? AND color_code = 'WH'", Long.class, id);
        call(delete("/api/admin/product-variants/" + wh), null).andExpect(jsonPath("$.code").value("COLOR_IMAGE_EXISTS"));
        call(delete("/api/admin/product-variants/" + bk), null).andExpect(jsonPath("$.code").value("VARIANT_IN_USE"));
        call(put("/api/admin/products/" + id + "/images"), "[{\"imageUrl\":\"/images/product/x.jpg\"}]").andExpect(status().isOk());
        call(delete("/api/admin/product-variants/" + wh), null).andExpect(status().isOk());
    }

    // ───────── 가격 ─────────

    /** 새 가격은 시작 시각에 앞 가격을 끝내 겹치지 않고, 지난 시각·잘못된 할인은 막으며, 시작 전 예약 가격만 지울 수 있어야 함(D80) */
    @Test
    void 새_가격은_그_시각에_앞_가격을_끝내고_예약가격은_지울수있음() throws Exception {
        admin("tpa6", 2);
        long id = create(code(), "");
        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":50000}").andExpect(status().isOk());
        LocalDateTime sale = LocalDateTime.now().plusDays(3).truncatedTo(ChronoUnit.MINUTES);
        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":50000,\"discountMethodCode\":\"RATE\",\"discountRate\":30,\"priceStartAt\":\"" + sale + "\"}")
                .andExpect(status().isOk());
        var rows = jdbc.queryForList("SELECT price_start_at, price_end_at, discount_method_code, worker_id FROM product_price_history WHERE product_id = ? ORDER BY price_start_at", id);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("price_end_at")).isEqualTo(sale);
        assertThat(rows.get(1).get("price_end_at")).isNull();
        assertThat(((Number) rows.get(1).get("worker_id")).longValue()).isEqualTo(adminId);

        // 그 사이에 넣은 가격은 다음 예약 가격 시작에 끝남(겹침 금지, D80)
        LocalDateTime mid = sale.minusDays(1);
        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":52000,\"discountMethodCode\":\"PRICE\",\"discountPrice\":45000,\"priceStartAt\":\"" + mid + "\"}")
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT price_end_at FROM product_price_history WHERE product_id = ? AND price_start_at = ?", LocalDateTime.class, id, mid)).isEqualTo(sale);

        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":50000,\"priceStartAt\":\"" + LocalDateTime.now().minusDays(1) + "\"}")
                .andExpect(jsonPath("$.code").value("PRICE_START_PASSED"));
        call(post("/api/admin/products/" + id + "/prices"), "{\"normalPrice\":50000,\"discountMethodCode\":\"PRICE\",\"discountPrice\":50000}")
                .andExpect(jsonPath("$.code").value("INVALID_DISCOUNT"));

        call(delete("/api/admin/products/" + id + "/prices?priceStartAt=" + mid), null).andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT price_end_at FROM product_price_history WHERE product_id = ? ORDER BY price_start_at", LocalDateTime.class, id).get(0))
                .isEqualTo(sale);   // 앞 가격이 다시 예약 가격 시작까지
        LocalDateTime first = jdbc.queryForObject("SELECT MIN(price_start_at) FROM product_price_history WHERE product_id = ?", LocalDateTime.class, id);
        call(delete("/api/admin/products/" + id + "/prices?priceStartAt=" + first), null).andExpect(jsonPath("$.code").value("PRICE_STARTED"));
    }

    // ───────── 권한·이미지 파일 ─────────

    /** 상품 권한이 없으면(상담 역할) 상품 목록을 못 보고, 상품 등록 같은 작업은 접속기록에 남아야 함 */
    @Test
    void 상품_권한이_없으면_못보고_작업은_접속기록에_남음() throws Exception {
        admin("tpa7", 3);   // 상담
        call(get("/api/admin/products"), null).andExpect(status().isForbidden());
        admin("tpa8", 2);
        long id = create(code(), "");
        var log = jdbc.queryForMap("SELECT * FROM admin_access_log WHERE admin_id = ? ORDER BY admin_access_log_id DESC LIMIT 1", adminId);
        assertThat(log.get("admin_menu_code")).isEqualTo("PRODUCT");
        assertThat(log.get("admin_task_code")).isEqualTo("EDIT");
        assertThat((String) log.get("lookup_condition_content")).contains("상품 등록", String.valueOf(id));
        call(get("/api/admin/products?keyword=관리자시험"), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").isNumber());
        Map<String, Object> codes = JsonPath.read(body(call(get("/api/admin/product-codes"), null)), "$");
        assertThat(codes).containsKeys("COLR", "SIZE", "NOTICE_TYPE");
    }

    /** 이미지 올리기는 진짜 그림 파일만 받아 /images/product/ 주소로 열리고, 그림이 아닌 파일은 INVALID_IMAGE_FILE로 막아야 함 */
    @Test
    void 이미지는_그림파일만_올라가고_주소로_열림() throws Exception {
        admin("tpa9", 2);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        String url = JsonPath.read(body(mvc.perform(multipart("/api/admin/product-images").file(new MockMultipartFile("file", "a.png", "image/png", png)).session(admin))
                .andExpect(status().isOk())), "$.imageUrl");
        assertThat(url).startsWith("/images/product/").endsWith(".png");
        mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(multipart("/api/admin/product-images").file(new MockMultipartFile("file", "a.png", "image/png", "<script>".getBytes())).session(admin))
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_FILE"));
        java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("uploads/product", url.substring(url.lastIndexOf('/') + 1)));
    }
}
