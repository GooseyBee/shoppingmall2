package com.shoppingmall.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/**
 * 점검 5단계(2026-12-23): 관리자 API 전부 × 역할 4개(전체·상품·상담·출고).
 * 역할의 권한(admin_role_permission)에 그 API의 메뉴×일이 없으면 403 NO_PERMISSION이어야 함(바꾸는 API 포함).
 * 보기(GET)는 권한이 있으면 403이 아니어야 함. 바꾸는 API는 실제로 바뀌지 않게 '없으면 막힘' 쪽만 봄.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminPermissionMatrixTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping;

    /** 관리자 API 하나의 정보(HTTP 방식·주소·권한 규칙·처리 메서드)를 담는 기록 */
    record Api(HttpMethod method, String path, AdminApi rule, HandlerMethod handler) {
        /** "GET /api/admin/..."처럼 방식과 주소를 이어 붙인 이름을 돌려줌 */
        String name() { return method + " " + path; }
    }

    /** 서버에 등록된 주소 중 @AdminApi가 붙은 /api/admin 주소를 모두 모아 이름 순으로 돌려줌 */
    List<Api> adminApis() {
        List<Api> out = new ArrayList<>();
        mapping.getHandlerMethods().forEach((info, h) -> {
            AdminApi rule = h.getMethodAnnotation(AdminApi.class);
            if (rule == null || info.getPathPatternsCondition() == null) return;
            for (String p : info.getPathPatternsCondition().getPatternValues()) {
                if (!p.startsWith("/api/admin")) continue;
                var methods = info.getMethodsCondition().getMethods();
                for (var m : methods.isEmpty() ? Set.of(org.springframework.web.bind.annotation.RequestMethod.GET) : methods)
                    out.add(new Api(HttpMethod.valueOf(m.name()), p, rule, h));
            }
        });
        out.sort(Comparator.comparing(Api::name));
        return out;
    }

    /** 주어진 역할로 시험용 관리자를 만들어 로그인과 2단계 인증까지 마친 세션을 돌려줌 */
    MockHttpSession login(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '권한표시험', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/admin/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) s = now;   // 로그인하면 세션이 새로 바뀜
        String setup = mvc.perform(get("/api/admin/auth/two-factor/setup").session(s)).andReturn().getResponse().getContentAsString();
        assertThat(setup).as("2단계 인증 등록 " + id).contains("secret");
        String secret = JsonPath.read(setup, "$.secret");
        mvc.perform(post("/api/admin/auth/two-factor").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")).andExpect(jsonPath("$.next").value("DONE"));
        return s;
    }

    /** 경로의 {id}는 1, 꼭 있어야 하는 요청 값은 1로 채움. 파일 올리기 API는 null(따로 보지 않음) */
    MockHttpServletRequestBuilder request(Api a, MockHttpSession s) {
        for (var p : a.handler().getMethodParameters())
            if (MultipartFile.class.isAssignableFrom(p.getParameterType()) || p.getParameterType() == MultipartFile[].class) return null;
        var b = MockMvcRequestBuilders.request(a.method(), a.path().replaceAll("\\{[^}]+}", "1")).session(s);
        for (var p : a.handler().getMethodParameters()) {
            RequestParam rp = p.getParameterAnnotation(RequestParam.class);
            if (rp != null && rp.required() && org.springframework.web.bind.annotation.ValueConstants.DEFAULT_NONE.equals(rp.defaultValue())) {
                String n = !rp.name().isEmpty() ? rp.name() : !rp.value().isEmpty() ? rp.value() : p.getParameterName();
                Class<?> t = p.getParameterType();
                if (n != null) b.param(n, t == java.time.LocalDateTime.class ? "2030-01-01T00:00:00" : t == java.time.LocalDate.class ? "2030-01-01" : "1");
            }
        }
        if (a.method() != HttpMethod.GET) {
            String body = "{}";   // 몸 모양이 틀리면 권한 검사 전에 400이라, 받는 모양에 맞춤
            for (var p : a.handler().getMethodParameters())
                if (p.hasParameterAnnotation(org.springframework.web.bind.annotation.RequestBody.class)) {
                    Class<?> t = p.getParameterType();
                    if (Collection.class.isAssignableFrom(t) || t.isArray()) body = "[]";
                    else if (t == Boolean.class || t == boolean.class) body = "true";
                    else if (t.isRecord()) {   // 기본형 칸(boolean·int 등)은 비우면 못 읽으므로 기본값을 넣음
                        var parts = new ArrayList<String>();
                        for (var c : t.getRecordComponents())
                            if (c.getType().isPrimitive()) parts.add("\"" + c.getName() + "\":" + (c.getType() == boolean.class ? "false" : "0"));
                        body = "{" + String.join(",", parts) + "}";
                    }
                }
            b.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return b;
    }

    /** 그 역할이 가진 권한을 "메뉴:일" 글자 묶음으로 DB에서 읽어 돌려줌 */
    Set<String> permissionsOf(long role) {
        return new HashSet<>(jdbc.queryForList("SELECT CONCAT(p.admin_menu_code, ':', p.admin_task_code) FROM admin_role_permission rp "
                + "JOIN admin_permission p USING (admin_permission_id) WHERE rp.admin_role_id = ?", String.class, role));
    }

    /** 역할 4개로 모든 관리자 API를 불러, 권한이 없으면 403 NO_PERMISSION, 보기 권한이 있으면 열려야 함(어긋난 것이 하나도 없어야 함) */
    @Test
    void 모든_관리자_API는_역할의_권한대로만_열린다() throws Exception {
        var apis = adminApis();
        assertThat(apis).hasSizeGreaterThan(50);
        List<String> wrong = new ArrayList<>(), skipped = new ArrayList<>();
        int checked = 0;
        long[] roles = {1, 2, 3, 4};
        for (long role : roles) {
            var s = login("permx" + role, role);
            boolean full = role == 1;
            var can = permissionsOf(role);
            for (var a : apis) {
                if (a.path().startsWith("/api/admin/auth")) continue;   // 로그인·로그아웃은 누구나
                boolean allowed = a.rule().fullOnly() ? full : full || can.contains(a.rule().menu() + ":" + a.rule().task());
                boolean read = a.method() == HttpMethod.GET;
                if (allowed && !read) continue;   // 바꾸는 API는 실제로 바꾸지 않음
                var b = request(a, s);
                if (b == null) { if (role == 2) skipped.add(a.name()); continue; }
                var res = mvc.perform(b).andReturn().getResponse();
                String body = res.getContentAsString();
                boolean denied = res.getStatus() == 403 && body.contains("NO_PERMISSION");
                checked++;
                if (allowed == denied)
                    wrong.add("역할 " + role + " " + a.name() + " (" + (a.rule().fullOnly() ? "전체만" : a.rule().menu() + ":" + a.rule().task())
                            + ") 기대 " + (allowed ? "열림" : "403") + ", 실제 " + res.getStatus());
            }
        }
        System.out.println("권한표 점검: API " + apis.size() + "개, 확인 " + checked + "번, 파일 올리기라 뺀 것 " + skipped);
        assertThat(wrong).isEmpty();
        assertThat(checked).isGreaterThan(100);
    }

    /** 로그인하지 않은 세션으로 관리자 API를 부르면 모두 401이나 403으로 막혀야 함 */
    @Test
    void 손님_로그인이나_로그인_없이는_관리자_API에_못_들어간다() throws Exception {
        for (var a : adminApis()) {
            if (a.path().startsWith("/api/admin/auth")) continue;
            var b = request(a, new MockHttpSession());
            if (b == null) continue;
            int st = mvc.perform(b).andReturn().getResponse().getStatus();
            assertThat(st).as(a.name()).isIn(401, 403);
        }
    }
}
