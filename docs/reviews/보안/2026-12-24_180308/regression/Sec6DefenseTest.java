package com.shoppingmall.sec6;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;
import com.shoppingmall.agent.CustomerTools;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

/**
 * 6차 보안 점검 회귀 시험(2026-12-24, 임시 복사본 전용, 저장소 코드에 넣지 않음).
 * "방어_" = 있어야 할 방어가 동작하는지, "관찰_" = 최신 기준과 다른 현재 동작을 그대로 재현(통과해도 개선 필요일 수 있음).
 */
@SpringBootTest(properties = "product.image-dir=build/test-uploads/product")
@AutoConfigureMockMvc
@Transactional
class Sec6DefenseTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired CryptoService crypto;
    @Autowired CustomerTools customerTools;
    @Value("${spring.datasource.url}") String url;
    @Value("${admin.cleaner-password}") String cleanerPassword;

    final ObjectMapper om = JsonMapper.builder().build();
    final LocalDateTime now = LocalDateTime.now().withNano(0);

    MockHttpSession memberLogin(MockHttpSession s, String id, String pw) throws Exception {
        var r = mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + id + "\",\"password\":\"" + pw + "\"}")).andExpect(status().isOk()).andReturn();
        return r.getRequest().getSession(false) instanceof MockHttpSession now ? now : s;
    }

    String newAdmin() {
        String id = "sec6adm" + System.nanoTime() % 100000;
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '6차시험', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), 1)");
        return id;
    }

    MockHttpSession adminPasswordOnly(String id) throws Exception {
        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/admin/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}")).andExpect(status().isOk()).andReturn();
        return r.getRequest().getSession(false) instanceof MockHttpSession now ? now : s;
    }

    MockHttpSession adminFull() throws Exception {
        var s = adminPasswordOnly(newAdmin());
        String secret = JsonPath.read(mvc.perform(get("/api/admin/auth/two-factor/setup").session(s)).andReturn().getResponse().getContentAsString(), "$.secret");
        mvc.perform(post("/api/admin/auth/two-factor").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")).andExpect(jsonPath("$.next").value("DONE"));
        return s;
    }

    long memberId(String loginId) {
        return jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_identifier = ?", Long.class, loginId);
    }

    // ───────── 01 회원 로그인 ─────────

    @Test
    void 방어_회원_로그인하면_세션_번호가_바뀌고_로그아웃하면_그_세션은_못_쓴다() throws Exception {
        var before = new MockHttpSession();
        String oldId = before.getId();
        var after = memberLogin(before, "user05", "Test12345!");
        assertThat(after.getId()).isNotEqualTo(oldId);
        mvc.perform(get("/api/members/me").session(after)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").session(after)).andExpect(status().isOk());
        assertThat(after.isInvalid()).isTrue();
        mvc.perform(get("/api/members/me").session(new MockHttpSession())).andExpect(status().isUnauthorized());
    }

    @Test
    void 방어_없는_아이디와_틀린_비밀번호는_같은_응답이라_아이디_유무를_알_수_없다() throws Exception {
        var a = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"loginId\":\"user05\",\"password\":\"Wrong12345!\"}")).andReturn().getResponse();
        var b = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"loginId\":\"nouser9x\",\"password\":\"Wrong12345!\"}")).andReturn().getResponse();
        assertThat(a.getStatus()).isEqualTo(b.getStatus());
        assertThat(a.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(b.getContentAsString(StandardCharsets.UTF_8));
        assertThat(a.getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Wrong12345!");
    }

    @Test
    void 관찰_한_IP에서_서로_다른_아이디_20개를_틀려도_IP_기준으로는_막지_않는다() throws Exception {
        for (int i = 0; i < 20; i++) {
            int st = mvc.perform(post("/api/auth/login").with(r -> { r.setRemoteAddr("203.0.113.7"); return r; })
                    .contentType(MediaType.APPLICATION_JSON).content("{\"loginId\":\"spray" + i + "x\",\"password\":\"Spring2026!!\"}")).andReturn().getResponse().getStatus();
            assertThat(st).as("시도 " + i).isNotEqualTo(429).isBetween(400, 499);
        }
        Integer logged = jdbc.queryForObject("SELECT COUNT(*) FROM login_history WHERE ip_address = '203.0.113.7' AND is_success = FALSE", Integer.class);
        assertThat(logged).isEqualTo(20);   // 실패 기록은 남음(탐지 재료)
    }

    // ───────── 02 비밀번호 정책 ─────────

    static boolean accepted(String pw) {
        try { Rules.password(pw); return true; } catch (ApiException e) { return false; }
    }

    @Test
    void 관찰_비밀번호_규칙은_길이_10에서_16과_문자_조합을_강제하고_흔한_비밀번호를_거르지_않는다() {
        assertThat(accepted("abcdefghijklmno")).as("15자 영문만(조합 강제)").isFalse();
        assertThat(accepted("correct horse battery staple")).as("공백 있는 긴 문장").isFalse();
        assertThat(accepted("a1".repeat(32))).as("64자").isFalse();
        assertThat(accepted("Abcdefgh12345678x")).as("17자").isFalse();
        assertThat(accepted("password1234")).as("흔한 비밀번호").isTrue();
        assertThat(accepted("qwer1234!!")).as("흔한 비밀번호(자판 순서)").isTrue();
        assertThat(accepted("orae123456")).as("브랜드 이름 포함").isTrue();
        assertThat(accepted("Test12345!")).isTrue();
        assertThat(accepted("abcdefgh1")).as("9자").isFalse();
    }

    @Test
    void 방어_비밀번호는_BCrypt_해시로만_저장된다() {
        String h = jdbc.queryForObject("SELECT password_hash FROM member_password WHERE member_id = ?", String.class, memberId("user05"));
        assertThat(h).matches("^\\$2[aby]\\$\\d{2}\\$.{53}$").doesNotContain("Test12345!");
        assertThat(encoder.matches("Test12345!", h)).isTrue();
    }

    @Test
    void 관찰_비밀번호를_바꿔도_다른_기기의_로그인은_그대로_살아_있다() throws Exception {
        var phone = memberLogin(new MockHttpSession(), "user05", "Test12345!");
        var pc = memberLogin(new MockHttpSession(), "user05", "Test12345!");
        mvc.perform(put("/api/members/me/password").session(pc).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"Test12345!\",\"newPassword\":\"Changed12345!\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/members/me").session(phone)).andExpect(status().isOk());
    }

    @Test
    void 관찰_비밀번호_변경의_지금_비밀번호_확인은_여러_번_틀려도_잠기지_않는다() throws Exception {
        var s = memberLogin(new MockHttpSession(), "user05", "Test12345!");
        for (int i = 0; i < 8; i++)
            mvc.perform(put("/api/members/me/password").session(s).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\":\"Guess" + i + "xxxx!\",\"newPassword\":\"Changed12345!\"}")).andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        mvc.perform(put("/api/members/me/password").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"Test12345!\",\"newPassword\":\"password1234\"}")).andExpect(status().isOk());   // 흔한 비밀번호로도 바뀜
    }

    // ───────── 03 관리자 ─────────

    @Test
    void 방어_비밀번호만_통과한_관리자는_2단계_인증_전에_관리자_API를_못_쓴다() throws Exception {
        var s = adminPasswordOnly(newAdmin());
        for (String u : List.of("/api/admin/members", "/api/admin/orders", "/api/admin/accounts", "/api/admin/access-logs?from=2026-01-01&to=2026-12-31"))
            assertThat(mvc.perform(get(u).session(s)).andReturn().getResponse().getStatus()).as(u).isIn(401, 403);
        // 관찰: 필수 칸이 빠지면 권한 확인보다 입력 확인이 먼저라 400(자료는 나오지 않음)
        var early = mvc.perform(get("/api/admin/access-logs").session(s)).andReturn().getResponse();
        assertThat(early.getStatus()).isEqualTo(400);
        assertThat(early.getContentAsString(StandardCharsets.UTF_8)).doesNotContain("admin_login").doesNotContain("rows");
        assertThat(mvc.perform(get("/api/admin/access-logs")).andReturn().getResponse().getStatus()).as("로그인 없이").isIn(400, 401, 403);
    }

    @Test
    void 방어_관리자_로그아웃하면_그_세션으로_관리자_API를_못_쓴다() throws Exception {
        var s = adminFull();
        mvc.perform(get("/api/admin/members").session(s)).andExpect(status().isOk());
        mvc.perform(post("/api/admin/auth/logout").session(s)).andExpect(status().isOk());
        assertThat(mvc.perform(get("/api/admin/members").session(s)).andReturn().getResponse().getStatus()).isIn(401, 403);
    }

    @Test
    void 방어_손님_세션으로는_관리자_이미지_올리기를_못_한다() throws Exception {
        var s = memberLogin(new MockHttpSession(), "user05", "Test12345!");
        var f = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0});
        assertThat(mvc.perform(multipart("/api/admin/product-images").file(f).session(s)).andReturn().getResponse().getStatus()).isIn(401, 403);
    }

    // ───────── 07 암호화 ─────────

    @Test
    void 방어_개인정보는_DB에_평문이_아니고_같은_값도_매번_다른_암호문이며_바꾸면_풀리지_않는다() {
        var row = jdbc.queryForMap("SELECT member_name, mobile_phone_number, email FROM member WHERE member_id = ?", memberId("user05"));
        String phoneEnc = (String) row.get("mobile_phone_number");
        String phone = crypto.decrypt(phoneEnc);
        assertThat(phone).matches("^01\\d{8,9}$");
        assertThat(phoneEnc).doesNotContain(phone);
        assertThat((String) row.get("member_name")).isNotEqualTo(crypto.decrypt((String) row.get("member_name")));
        String a = crypto.encrypt("01012345678"), b = crypto.encrypt("01012345678");
        assertThat(a).isNotEqualTo(b);
        assertThat(crypto.decrypt(a)).isEqualTo("01012345678");
        char[] t = a.toCharArray();
        int i = t.length / 2;
        t[i] = t[i] == 'A' ? 'B' : 'A';
        assertThatThrownBy(() -> crypto.decrypt(new String(t))).isInstanceOf(RuntimeException.class);
    }

    // ───────── 10·13·16 입력 검증, 금액 ─────────

    long product(int price) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, max_purchase_quantity, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?,?, 'ON_SALE', ?, NULL, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "S6" + System.nanoTime() % 1000000, "6차시험", now.minusDays(1));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')", id, now.minusDays(1), price);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 5)", id, "S6V" + id);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @Test
    void 방어_손님이_보낸_가격_칸은_무시되고_서버가_계산한_금액만_쓴다() throws Exception {
        long v = product(30000);
        String body = mvc.perform(post("/api/orders/quote").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":1,\"price\":1,\"unitPrice\":1}],\"productAmount\":1,\"expectedPaymentAmount\":1,\"postalCode\":\"04524\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(body, "$.productAmount")).intValue()).isEqualTo(30000);
        assertThat(((Number) JsonPath.read(body, "$.expectedPaymentAmount")).intValue()).isGreaterThanOrEqualTo(30000);
    }

    @Test
    void 방어_수량과_적립금에_이상한_숫자를_넣어도_서버_오류_없이_거절한다() throws Exception {
        long v = product(30000);
        for (String q : List.of("0", "-1", "2147483647", "-2147483648", "\"1e9\"", "null")) {
            var r = mvc.perform(post("/api/orders/quote").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":" + q + "}],\"postalCode\":\"04524\"}")).andReturn().getResponse();
            assertThat(r.getStatus()).as("수량 " + q).isBetween(400, 499);
        }
        // 관찰: 소수 수량 1.5는 거절하지 않고 1로 바꿔 받음(Jackson 기본 변환)
        String half = mvc.perform(post("/api/orders/quote").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":1.5}],\"postalCode\":\"04524\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(half, "$.productAmount")).intValue()).isEqualTo(30000);
        var s = memberLogin(new MockHttpSession(), "user05", "Test12345!");
        for (String p : List.of("-1000", "999999999")) {
            var r = mvc.perform(post("/api/orders/quote").session(s).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"items\":[{\"productVariantId\":" + v + ",\"quantity\":1}],\"postalCode\":\"04524\",\"usedPointAmount\":" + p + "}")).andReturn().getResponse();
            assertThat(r.getStatus()).as("적립금 " + p).isBetween(400, 499);
        }
    }

    // ───────── 20 오류 메시지 ─────────

    @Test
    void 방어_깨진_요청에는_내부_정보_없이_정해진_모양으로_답한다() throws Exception {
        for (String bad : List.of("{bad json", "{\"loginId\":[1,2],\"password\":{}}", "")) {
            MockHttpServletResponse r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(bad)).andReturn().getResponse();
            String b = r.getContentAsString(StandardCharsets.UTF_8);
            assertThat(r.getStatus()).as(bad).isBetween(400, 499);
            assertThat(b).as(bad).doesNotContain("Exception").doesNotContain("at com.").doesNotContain("jackson").doesNotContain("SQL");
        }
    }

    // ───────── 17 DB 계정 권한 ─────────

    @Test
    void 방어_평소_서버_계정은_전역_권한과_표_구조_변경_권한이_없다() {
        List<String> g = jdbc.queryForList("SHOW GRANTS FOR CURRENT_USER()", String.class);
        assertThat(g).isNotEmpty();
        assertThat(g.get(0)).startsWith("GRANT USAGE ON *.*");
        for (String line : g) {
            assertThat(line).as(line).doesNotContain("ALL PRIVILEGES").doesNotContain("GRANT OPTION").doesNotContain("DROP").doesNotContain("ALTER")
                    .doesNotContain(" CREATE").doesNotContain("FILE").doesNotContain("SUPER").doesNotContain("PROCESS");
        }
        assertThatThrownBy(() -> jdbc.queryForList("SELECT user FROM mysql.user")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.execute("CREATE TABLE sec6_probe (x INT)")).isInstanceOf(Exception.class);
    }

    @Test
    void 방어_기록_삭제_계정은_더하기_고치기_권한이_없다() {
        var c = new JdbcTemplate(new DriverManagerDataSource(url, "shop_cleaner", cleanerPassword));
        List<String> g = c.queryForList("SHOW GRANTS FOR CURRENT_USER()", String.class);
        System.out.println("[6차] shop_cleaner 권한 " + g);
        for (String line : g.subList(1, g.size()))
            assertThat(line).as(line).doesNotContain("INSERT").doesNotContain("UPDATE").doesNotContain("DROP").doesNotContain("ALL PRIVILEGES");
        assertThatThrownBy(() -> c.queryForList("SELECT * FROM member LIMIT 1")).isInstanceOf(Exception.class);
    }

    // ───────── 26 AI 에이전트 ─────────

    @Test
    void 방어_손님_AI_도구는_다른_손님의_주문번호를_없다고_하고_취소도_못_한다() throws Exception {
        long me = memberId("user05");
        String other = jdbc.queryForObject("SELECT order_number FROM orders WHERE member_id IS NOT NULL AND member_id <> ? ORDER BY order_id LIMIT 1", String.class, me);
        var in = om.readTree("{\"order_number\":\"" + other + "\",\"reason\":\"시험\",\"title\":\"t\",\"content\":\"c\"}");
        for (String tool : List.of("order_status", "cancel_unpaid_order"))
            assertThatThrownBy(() -> customerTools.run(tool, in, me)).as(tool).isInstanceOf(ApiException.class).hasMessageContaining("주문을 찾을 수 없습니다");
        Object mine = customerTools.run("my_orders", om.readTree("{}"), me);
        String json = om.writeValueAsString(mine);
        List<String> mineNumbers = jdbc.queryForList("SELECT order_number FROM orders WHERE member_id = ?", String.class, me);
        assertThat(json).doesNotContain(other);
        List<String> shown = JsonPath.read(json, "$[*].order_number");
        assertThat(mineNumbers).containsAll(shown);
        assertThatCode(() -> customerTools.run("my_orders", om.readTree("{\"member_id\":1}"), me)).doesNotThrowAnyException();   // 입력의 회원번호는 쓰지 않음(세션 번호만)
    }
}
