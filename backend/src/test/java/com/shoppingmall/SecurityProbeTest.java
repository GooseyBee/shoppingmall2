package com.shoppingmall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/**
 * 공격 흉내 시험(6단계 2, 2026-12-23): 보안 머리글, SQL 주입 글자, 이미지인 척하는 파일.
 * 화면에 스크립트를 넣는 것(XSS)은 화면이 글자로만 넣는지라 브라우저에서 따로 확인함(6단계 문서).
 */
@SpringBootTest(properties = "product.image-dir=build/test-uploads/product")
@AutoConfigureMockMvc
@Transactional
class SecurityProbeTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    static final List<String> INJECTIONS = List.of("' OR '1'='1", "1; DROP TABLE member; --", "\" OR 1=1 --", "%' OR 1=1 #", "1 UNION SELECT admin_password_hash FROM admin",
            "\\'; SELECT SLEEP(5); --", "<script>alert(1)</script>");

    /** 전체 관리 역할로 시험용 관리자를 만들어 로그인과 2단계 인증까지 마친 세션을 돌려줌 */
    MockHttpSession admin() throws Exception {
        String id = "secprobe" + System.nanoTime() % 100000;
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '공격시험', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), 1)");
        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/admin/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) s = now;
        String secret = JsonPath.read(mvc.perform(get("/api/admin/auth/two-factor/setup").session(s)).andReturn().getResponse().getContentAsString(), "$.secret");
        mvc.perform(post("/api/admin/auth/two-factor").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")).andExpect(jsonPath("$.next").value("DONE"));
        return s;
    }

    /** 모든 응답에 nosniff·Referrer-Policy·CSP 보안 머리글이 붙고, 관리자 주소는 더 좁은 CSP(frame-ancestors 'none')여야 함 */
    @Test
    void 모든_응답에_보안_머리글이_붙고_관리자는_더_좁은_CSP() throws Exception {
        for (String u : List.of("/shop/index.html", "/api/categories", "/api/members/me", "/favicon.svg")) {
            var res = mvc.perform(get(u)).andReturn().getResponse();
            assertThat(res.getHeader("X-Content-Type-Options")).as(u).isEqualTo("nosniff");
            assertThat(res.getHeader("Referrer-Policy")).as(u).isEqualTo("strict-origin-when-cross-origin");
            assertThat(res.getHeader("Content-Security-Policy")).as(u).contains("frame-ancestors 'self'");
        }
        var adminPage = mvc.perform(get("/api/admin/auth/me")).andReturn().getResponse();
        assertThat(adminPage.getHeader("Content-Security-Policy")).contains("default-src 'self'").contains("frame-ancestors 'none'");
    }

    /** SQL 주입 글자를 관리자 검색·로그인·비회원 주문 조회·상품 목록에 넣어도 500 오류가 없고, 다른 자료가 나오거나 표가 바뀌지 않아야 함 */
    @Test
    void SQL_주입_글자를_넣어도_서버_오류가_없고_다른_사람_자료가_안_나온다() throws Exception {
        var s = admin();
        Integer members = jdbc.queryForObject("SELECT COUNT(*) FROM member", Integer.class);
        for (String bad : INJECTIONS) {
            // 관리자 검색(LIKE)
            var m = mvc.perform(get("/api/admin/members").session(s).param("loginId", bad)).andReturn().getResponse();
            assertThat(m.getStatus()).as("members " + bad).isLessThan(500);
            if (m.getStatus() == 200) assertThat(((Number) JsonPath.read(m.getContentAsString(), "$.total")).intValue()).as(bad).isLessThan(members);
            var o = mvc.perform(get("/api/admin/orders").session(s).param("orderNumber", bad).param("memberLoginId", bad)).andReturn().getResponse();
            assertThat(o.getStatus()).as("orders " + bad).isLessThan(500);
            if (o.getStatus() == 200) assertThat(((Number) JsonPath.read(o.getContentAsString(), "$.total")).intValue()).as(bad).isZero();
            // 손님: 로그인·비회원 주문 조회·상품 목록 거르기
            var anon = new MockHttpSession();
            assertThat(mvc.perform(post("/api/auth/login").session(anon).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"loginId\":" + quote(bad) + ",\"password\":" + quote(bad) + "}")).andReturn().getResponse().getStatus()).as("login " + bad).isBetween(400, 499);
            assertThat(mvc.perform(post("/api/guest-orders/lookup").session(anon).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"orderNumber\":" + quote(bad) + ",\"password\":" + quote(bad) + "}")).andReturn().getResponse().getStatus()).as("guest " + bad).isBetween(400, 499);
            var list = mvc.perform(get("/api/display-groups/1/products").param("sort", bad).param("color", bad).param("size", bad)).andReturn().getResponse();
            assertThat(list.getStatus()).as("list " + bad).isLessThan(500);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member", Integer.class)).isEqualTo(members);   // 표가 그대로
    }

    /** HTML·SVG·실행 파일은 이름이 이미지여도 막고, 앞부분만 JPEG인 파일은 새 .jpg 이름으로 저장해 image/jpeg + nosniff로만 내보내야 함 */
    @Test
    void 이미지인_척하는_파일은_막고_앞부분만_이미지인_파일도_이미지로만_내보낸다() throws Exception {
        var s = admin();
        // HTML·SVG(스크립트를 담을 수 있음)·실행 파일은 이름이 .jpg여도 막음
        for (var f : List.of(new MockMultipartFile("file", "a.jpg", "image/jpeg", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("file", "b.svg", "image/svg+xml", "<svg xmlns='http://www.w3.org/2000/svg' onload='alert(1)'/>".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("file", "c.png", "image/png", new byte[] {'M', 'Z', 0, 0}))) {
            mvc.perform(multipart("/api/admin/product-images").file(f).session(s)).andExpect(status().isBadRequest());
        }
        // 앞부분만 JPEG이고 뒤에 HTML을 붙인 파일: 받되 새 이름 .jpg로 저장하고, 내보낼 때 image/jpeg + nosniff
        byte[] poly = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, '<', 'h', 't', 'm', 'l', '>'};
        var up = mvc.perform(multipart("/api/admin/product-images").file(new MockMultipartFile("file", "../../evil.html", "text/html", poly)).session(s))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(up, "$.imageUrl");
        assertThat(url).startsWith("/images/product/").endsWith(".jpg").doesNotContain("evil").doesNotContain("..");
        var served = mvc.perform(get(url)).andReturn().getResponse();
        assertThat(served.getContentType()).isEqualTo("image/jpeg");
        assertThat(served.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        Files.deleteIfExists(Path.of("build/test-uploads/product").resolve(url.substring("/images/product/".length())));   // 시험이 만든 파일만 지움
    }

    /** 글을 JSON 따옴표 글자로 감싸(역슬래시·따옴표는 이스케이프) 돌려줌 */
    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** 다른 사이트 Origin·Referer(또는 Origin null)로 보낸 바꾸는 요청은 CROSS_SITE_REQUEST로 거절하고, 우리 주소·읽기 요청·토스 웹훅은 막지 않아야 함 */
    @Test
    void 다른_사이트에서_보낸_바꾸는_요청은_Origin을_보고_거절() throws Exception {
        String body = "{\"loginId\":\"nobody\",\"password\":\"x\"}";
        mvc.perform(post("/api/admin/auth/login").header("Origin", "https://evil.example").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CROSS_SITE_REQUEST"));
        mvc.perform(post("/api/admin/auth/login").header("Referer", "https://evil.example/page").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value("CROSS_SITE_REQUEST"));   // Origin이 없으면 Referer로
        mvc.perform(post("/api/admin/auth/login").header("Origin", "null").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value("CROSS_SITE_REQUEST"));
        mvc.perform(post("/api/admin/auth/login").header("Origin", "http://localhost").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));          // 우리 주소면 원래대로
        mvc.perform(get("/api/banks").header("Origin", "https://evil.example")).andExpect(status().isOk());   // 읽기는 막지 않음
        mvc.perform(post("/api/payments/toss/webhook").header("Origin", "https://evil.example").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("CROSS_SITE_REQUEST"));   // 토스 웹훅은 빼 둠
    }
}
