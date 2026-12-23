package com.shoppingmall.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.web.AdminAuthController;

/**
 * 관리자 시험(5-7). 개발 DB에서 돌지만 @Transactional이라 끝나면 되돌린다.
 * 예시 관리자는 사람이 로그인해서 값이 바뀔 수 있으므로 시험용 관리자를 따로 만들어 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminFlowTest {

    static final String PW = "Admin12345!";
    static final long FULL = 1, PRODUCT = 2, CS = 3, SHIPPING = 4;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired AdminRecordCleaner cleaner;
    @Autowired FirstAdmin firstAdmin;
    @Autowired AdminAuthService auth;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    @Value("${spring.datasource.url}") String url;
    @Value("${spring.flyway.password}") String migratePassword;
    @Value("${admin.cleaner-password}") String cleanerPassword;

    /** 브라우저 하나 */
    class Browser {
        MockHttpSession session = new MockHttpSession();
        String secret;

        ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
            if (session.isInvalid()) session = new MockHttpSession();
            if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
            var r = mvc.perform(b.session(session));
            if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) session = s;
            return r;
        }

        ResultActions password(String id, String pw) throws Exception {
            return call(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"" + pw + "\"}");
        }

        ResultActions code(String code) throws Exception {
            return call(post("/api/admin/auth/two-factor"), "{\"code\":\"" + code + "\"}");
        }

        String setup() throws Exception {
            String body = call(get("/api/admin/auth/two-factor/setup"), null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.qrImage", startsWith("data:image/svg+xml;base64,"))).andReturn().getResponse().getContentAsString();
            return secret = JsonPath.read(body, "$.secret");
        }

        Browser login(String id) throws Exception {
            password(id, PW).andExpect(status().isOk()).andExpect(jsonPath("$.next").value("SETUP_TWO_FACTOR"));
            setup();
            code(now(secret, 0)).andExpect(status().isOk()).andExpect(jsonPath("$.next").value("DONE"));
            return this;
        }

        ResultActions get_(String path) throws Exception {
            return call(get("/api/admin" + path), null);
        }

        ResultActions post_(String path, String json) throws Exception {
            return call(post("/api/admin" + path), json);
        }

        ResultActions put_(String path, String json) throws Exception {
            return call(put("/api/admin" + path), json);
        }
    }

    static String now(String secret, int plusSteps) {
        return Totp.code(secret, Totp.step(Instant.now().getEpochSecond()) + plusSteps);
    }

    long admin(String id, long role, boolean mustChange) {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, "
                + "is_password_change_required) VALUES (?, '시험관리자', ?, NOW(), ?)", id, encoder.encode(PW), mustChange);
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    Browser full(String id) throws Exception {
        admin(id, FULL, false);
        return new Browser().login(id);
    }

    List<Map<String, Object>> logs(String enteredId) {
        return jdbc.queryForList("SELECT * FROM admin_access_log WHERE entered_login_identifier = ? ORDER BY admin_access_log_id", enteredId);
    }

    List<Map<String, Object>> history(long targetAdmin) {
        return jdbc.queryForList("SELECT * FROM admin_permission_change_history WHERE target_admin_id = ? ORDER BY 1", targetAdmin);
    }

    // ───────── 로그인 ─────────

    @Test
    void 인증번호_계산은_RFC6238_시험값과_같음() {
        String secret = Totp.base32("12345678901234567890".getBytes());   // RFC 6238 부록 B, SHA1. 8자리 값의 뒤 6자리
        assertThat(Totp.code(secret, Totp.step(59))).isEqualTo("287082");
        assertThat(Totp.code(secret, Totp.step(1111111109))).isEqualTo("081804");
        assertThat(Totp.code(secret, Totp.step(1111111111))).isEqualTo("050471");
        assertThat(Totp.code(secret, Totp.step(2000000000))).isEqualTo("279037");
        assertThat(Totp.match(secret, "287082", 59 + 30, -1)).isEqualTo(1);    // 지난 번호 한 칸까지
        assertThat(Totp.match(secret, "287082", 59 + 61, -1)).isEqualTo(-1);   // 두 칸 지나면 안 됨
        assertThat(Totp.match(secret, "287082", 59, 1)).isEqualTo(-1);         // 쓴 번호는 안 됨
    }

    @Test
    void 첫_로그인은_2단계인증_등록과_비밀번호_변경을_마쳐야_메뉴가_열림() throws Exception {
        long id = admin("tproduct", PRODUCT, true);
        Browser b = new Browser();
        b.get_("/roles").andExpect(status().isUnauthorized());
        b.password("tproduct", PW).andExpect(jsonPath("$.next").value("SETUP_TWO_FACTOR"));
        b.get_("/auth/me").andExpect(status().isUnauthorized());
        b.setup();
        b.code(now(b.secret, 0)).andExpect(jsonPath("$.next").value("CHANGE_PASSWORD"));
        b.get_("/auth/me").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        b.post_("/auth/password", "{\"newPassword\":\"short\"}").andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
        b.post_("/auth/password", "{\"newPassword\":\"" + PW + "\"}").andExpect(jsonPath("$.code").value("SAME_PASSWORD"));
        b.post_("/auth/password", "{\"newPassword\":\"NewPass12345\"}").andExpect(jsonPath("$.next").value("DONE"));
        b.get_("/auth/me").andExpect(status().isOk()).andExpect(jsonPath("$.permissions", hasItem("PRODUCT:EDIT")))
                .andExpect(jsonPath("$.permissions", not(hasItem("MEMBER:VIEW"))));
        b.get_("/roles").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NO_PERMISSION"));

        // 비밀값은 암호문으로 저장, QR은 다시 볼 수 없음
        assertThat(jdbc.queryForObject("SELECT two_factor_secret FROM admin WHERE admin_id = ?", String.class, id)).startsWith("v1:").doesNotContain(b.secret);
        Browser again = new Browser();
        again.password("tproduct", "NewPass12345").andExpect(jsonPath("$.next").value("TWO_FACTOR"));
        again.get_("/auth/two-factor/setup").andExpect(status().isConflict());
        again.code(now(b.secret, 0)).andExpect(status().isUnauthorized());   // 방금 쓴 번호
        again.code(now(b.secret, 1)).andExpect(jsonPath("$.next").value("DONE"));
        again.post_("/auth/logout", null).andExpect(status().isOk());
        again.get_("/auth/me").andExpect(status().isUnauthorized());
        assertThat(logs("tproduct")).extracting(l -> l.get("admin_task_code")).containsExactly("LOGIN", "EDIT", "VIEW", "LOGIN_FAIL", "LOGIN", "LOGOUT");
        assertThat(logs("tproduct").get(2)).containsEntry("is_access_denied", true).containsEntry("admin_menu_code", "ADMIN");   // 권한이 없어 거절된 요청
    }

    @Test
    void 개발용_번호가_켜져_있으면_QR_등록_없이_그_번호로_2단계를_통과() throws Exception {
        org.springframework.test.util.ReflectionTestUtils.setField(auth, "devCode", "1234");
        try {
            long id = admin("tdev", CS, false);
            Browser b = new Browser();
            b.password("tdev", PW).andExpect(jsonPath("$.next").value("TWO_FACTOR"));   // 등록 화면을 건너뜀
            b.code("9999").andExpect(jsonPath("$.code").value("TWO_FACTOR_FAILED"));     // 다른 번호는 실패(횟수도 셈)
            b.code("1234").andExpect(jsonPath("$.next").value("DONE"));
            b.get_("/auth/me").andExpect(status().isOk());
            assertThat(jdbc.queryForObject("SELECT two_factor_secret FROM admin WHERE admin_id = ?", String.class, id)).isNull();   // 비밀값은 등록 안 됨
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(auth, "devCode", "");
        }
        Browser off = new Browser();
        off.password("tdev", PW).andExpect(jsonPath("$.next").value("SETUP_TWO_FACTOR"));   // 끄면 원래대로
        off.setup();
        off.code("1234").andExpect(jsonPath("$.code").value("TWO_FACTOR_FAILED"));
    }

    @Test
    void 허용_IP가_있는_서버에서_개발용_번호가_켜져_있으면_서버가_안_켜짐() {
        org.springframework.test.util.ReflectionTestUtils.setField(auth, "devCode", "1234");
        org.springframework.test.util.ReflectionTestUtils.setField(auth, "allowedIps", "203.0.113.10");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> org.springframework.test.util.ReflectionTestUtils.invokeMethod(auth, "checkDevCode"))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("ADMIN_TWO_FACTOR_DEV_CODE");
            org.springframework.test.util.ReflectionTestUtils.setField(auth, "allowedIps", "");
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(auth, "checkDevCode");   // 개발 서버(허용 IP 없음)는 경고만
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(auth, "devCode", "");
            org.springframework.test.util.ReflectionTestUtils.setField(auth, "allowedIps", "");
        }
    }

    @Test
    void 비밀번호와_인증번호를_합쳐_5번_틀리면_30분_잠금_기한이_지나면_풀림() throws Exception {
        long id = admin("tlock", CS, false);
        Browser b = new Browser();
        for (int i = 0; i < 3; i++) b.password("tlock", "Wrong12345!").andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        b.password("tlock", PW).andExpect(status().isOk());   // 비밀번호만 맞아서는 횟수가 0이 되지 않음
        b.setup();
        b.code("abc").andExpect(jsonPath("$.code").value("TWO_FACTOR_FAILED"));
        b.code("12").andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        b.code(now(b.secret, 0)).andExpect(status().isLocked());
        b.password("tlock", PW).andExpect(status().isLocked());
        assertThat(logs("tlock")).hasSize(7).allMatch(l -> l.get("admin_task_code").equals("LOGIN_FAIL") && l.get("admin_id").equals(id));

        jdbc.update("UPDATE admin SET locked_until_at = NOW() - INTERVAL 1 SECOND WHERE admin_id = ?", id);
        b.password("tlock", "Wrong12345!").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT login_failure_count FROM admin WHERE admin_id = ?", Integer.class, id)).isEqualTo(1);
        new Browser().login("tlock");
        assertThat(jdbc.queryForObject("SELECT login_failure_count FROM admin WHERE admin_id = ?", Integer.class, id)).isZero();
    }

    @Test
    void 없는_아이디와_중지된_계정의_실패도_기록됨() throws Exception {
        new Browser().password("nobody77", PW).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        assertThat(logs("nobody77")).hasSize(1).allMatch(l -> l.get("admin_id") == null && l.get("admin_task_code").equals("LOGIN_FAIL"));
        long id = admin("tstopped", CS, false);
        jdbc.update("UPDATE admin SET admin_status_code = 'SUSPENDED', admin_suspended_at = NOW() WHERE admin_id = ?", id);
        new Browser().password("tstopped", PW).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ADMIN_SUSPENDED"));
        assertThat(logs("tstopped")).hasSize(1);
    }

    @Test
    void 손님_로그인과_섞이지_않음() throws Exception {
        Browser b = new Browser();
        b.call(post("/api/auth/login"), "{\"loginId\":\"user15\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        b.get_("/auth/me").andExpect(status().isUnauthorized());
        admin("tmix", CS, false);
        b.login("tmix");
        b.call(get("/api/members/me"), null).andExpect(status().isUnauthorized());
    }

    // ───────── 계정 ─────────

    @Test
    void 아이디_모양은_DB도_막음() {
        for (String bad : List.of("abc", "Owner99", "has space", "a".repeat(17)))
            assertThatThrownBy(() -> admin(bad, CS, false)).as(bad).hasMessageContaining("ck_admin_text");
    }

    @Test
    void 계정_발급부터_중지까지_바로_적용되고_이력이_남음() throws Exception {
        Browser boss = full("tboss");
        boss.post_("/accounts", "{\"loginId\":\"AB\",\"name\":\"새사람\",\"roleIds\":[4]}").andExpect(jsonPath("$.code").value("INVALID_LOGIN_ID"));
        String body = boss.post_("/accounts", "{\"loginId\":\"tnew\",\"name\":\"새사람\",\"roleIds\":[4]}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String temp = JsonPath.read(body, "$.temporaryPassword");
        long id = ((Number) JsonPath.read(body, "$.adminId")).longValue();
        boss.post_("/accounts", "{\"loginId\":\"tnew\",\"name\":\"또\",\"roleIds\":[4]}").andExpect(jsonPath("$.code").value("DUPLICATE_LOGIN_ID"));

        Browser b = new Browser();
        b.password("tnew", temp).andExpect(status().isOk());
        b.setup();
        b.code(now(b.secret, 0)).andExpect(jsonPath("$.next").value("CHANGE_PASSWORD"));
        b.post_("/auth/password", "{\"newPassword\":\"" + PW + "\"}").andExpect(status().isOk());
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", hasItem("DELIVERY:EDIT")));

        // 출고 → 상품: 로그인한 채로 바로 바뀜
        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[2],\"reason\":\"업무 변경\"}").andExpect(jsonPath("$.changed").value(2));
        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[2]}").andExpect(jsonPath("$.code").value("SAME_ROLE"));
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", hasItem("PRODUCT:EDIT"))).andExpect(jsonPath("$.permissions", not(hasItem("DELIVERY:EDIT"))));
        b.get_("/accounts").andExpect(status().isForbidden());

        boss.post_("/accounts/" + id + "/suspend", "{\"reason\":\"퇴사\"}").andExpect(status().isOk());
        b.get_("/auth/me").andExpect(status().isUnauthorized());
        String at = "SELECT admin_suspended_at IS NOT NULL FROM admin WHERE admin_id = ?";
        assertThat(jdbc.queryForObject(at, Boolean.class, id)).isTrue();
        boss.post_("/accounts/" + id + "/reactivate", "{\"reason\":\" \"}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject(at, Boolean.class, id)).isFalse();
        assertThat(history(id)).extracting(h -> h.get("permission_change_type_code")).containsExactly("ACCOUNT_CREATE", "ROLE_ADD", "ROLE_REMOVE", "SUSPEND", "REACTIVATE");
        assertThat(history(id)).extracting(h -> h.get("target_admin_role_id")).containsExactly(SHIPPING, PRODUCT, SHIPPING, null, null);
        assertThat(history(id).get(1)).containsEntry("permission_change_reason", "업무 변경");
        assertThat(history(id).get(4).get("permission_change_reason")).isNull();
    }

    @Test
    void 역할을_여러_개_맡으면_권한을_모두_쓰고_빼면_바로_못_씀() throws Exception {
        Browser boss = full("tboss");
        long id = admin("tcs1", CS, false);
        Browser b = new Browser().login("tcs1");
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", not(hasItem("DELIVERY:EDIT"))));

        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[4,3],\"reason\":\"연말\"}").andExpect(jsonPath("$.changed").value(1));
        b.get_("/auth/me").andExpect(jsonPath("$.roleName").value("상담, 출고")).andExpect(jsonPath("$.full").value(false))
                .andExpect(jsonPath("$.permissions", hasItem("DELIVERY:EDIT"))).andExpect(jsonPath("$.permissions", hasItem("PAYMENT:VIEW")));
        boss.get_("/accounts").andExpect(jsonPath("$[?(@.loginId == 'tcs1')].roles[*].name", org.hamcrest.Matchers.contains("상담", "출고")));

        // 다른 역할과 함께 맡은 사람이 있어도 역할을 끌 수 없음
        jdbc.update("UPDATE admin SET admin_status_code = 'SUSPENDED', admin_suspended_at = NOW() WHERE admin_id <> ? "
                + "AND admin_id IN (SELECT admin_id FROM admin_role_assignment WHERE admin_role_id = 4)", id);
        boss.put_("/roles/4/used", "{\"used\":false}").andExpect(jsonPath("$.code").value("ROLE_IN_USE"));

        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[3]}").andExpect(jsonPath("$.changed").value(1));
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", not(hasItem("DELIVERY:EDIT")))).andExpect(jsonPath("$.permissions", hasItem("PAYMENT:VIEW")));
        for (String none : List.of("[]", "null", "[null]"))   // 마지막 역할은 못 뺌(조건 281)
            boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":" + none + "}").andExpect(jsonPath("$.code").value("INVALID_ROLE"));
        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[3,99]}").andExpect(jsonPath("$.code").value("INVALID_ROLE"));
        boss.put_("/roles/4/used", "{\"used\":false}").andExpect(status().isOk());
        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[3,4]}").andExpect(jsonPath("$.code").value("INVALID_ROLE"));   // 꺼진 역할
        assertThat(history(id)).extracting(h -> h.get("permission_change_type_code")).containsExactly("ROLE_ADD", "ROLE_REMOVE");

        // FULL을 다른 역할과 함께 맡으면 전체 관리
        boss.put_("/accounts/" + id + "/roles", "{\"roleIds\":[1,3]}").andExpect(status().isOk());
        b.get_("/auth/me").andExpect(jsonPath("$.full").value(true));
        b.get_("/accounts").andExpect(status().isOk());
    }

    @Test
    void 발급할_때_역할을_여러_개_주면_첫_역할은_발급_줄에_나머지는_더함_줄에() throws Exception {
        Browser boss = full("tboss");
        boss.post_("/accounts", "{\"loginId\":\"tnew\",\"name\":\"새사람\",\"roleIds\":[]}").andExpect(jsonPath("$.code").value("INVALID_ROLE"));
        String body = boss.post_("/accounts", "{\"loginId\":\"tnew\",\"name\":\"새사람\",\"roleIds\":[4,2]}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.adminId")).longValue();
        assertThat(history(id)).extracting(h -> h.get("permission_change_type_code") + ":" + h.get("target_admin_role_id"))
                .containsExactly("ACCOUNT_CREATE:2", "ROLE_ADD:4");
    }

    @Test
    void 자기_계정과_마지막_전체관리는_못_바꿈() throws Exception {
        long me = admin("tlast1", FULL, false), other = admin("tlast2", FULL, false);
        Browser b = new Browser().login("tlast1");
        b.put_("/accounts/" + me + "/roles", "{\"roleIds\":[1,3]}").andExpect(jsonPath("$.code").value("SELF"));
        for (String what : List.of("suspend", "reset-password", "reset-two-factor"))
            b.post_("/accounts/" + me + "/" + what, "{}").andExpect(jsonPath("$.code").value("SELF"));
        jdbc.update("UPDATE admin SET admin_status_code = 'SUSPENDED', admin_suspended_at = NOW() WHERE admin_id IN (SELECT admin_id FROM admin_role_assignment WHERE admin_role_id = 1) AND admin_id NOT IN (?, ?)", me, other);
        b.post_("/accounts/" + other + "/suspend", "{}").andExpect(status().isOk());   // 한 명 남음(나)

        // 다른 사람이 나를 중지하려 해도 마지막 한 명이면 거절. 화면에서는 생기지 않는 상황이라 서비스를 바로 부름
        var by = new com.shoppingmall.admin.AdminPrincipal(other, "tlast2", "시험", true, "전체 관리", false, java.util.Set.of());
        var service = new AdminAccountService(jdbc, encoder, new PermissionHistory(jdbc));
        assertThatThrownBy(() -> service.suspend(me, null, by)).hasMessageContaining("적어도 1명");
        assertThatThrownBy(() -> service.changeRoles(me, List.of(CS), null, by)).hasMessageContaining("적어도 1명");
        assertThat(service.changeRoles(me, List.of(FULL, CS), null, by)).isEqualTo(1);   // FULL을 그대로 두고 더하는 것은 됨
    }

    @Test
    void 비밀번호와_2단계인증을_초기화하면_옛_로그인이_풀리고_잠금도_풀림() throws Exception {
        Browser boss = full("tboss");
        long id = admin("tcs1", CS, false);
        Browser b = new Browser().login("tcs1");
        jdbc.update("UPDATE admin SET login_failure_count = 5, locked_until_at = NOW() + INTERVAL 10 MINUTE WHERE admin_id = ?", id);
        String temp = JsonPath.read(boss.post_("/accounts/" + id + "/reset-password", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.temporaryPassword");
        b.get_("/auth/me").andExpect(status().isUnauthorized());
        Browser c = new Browser();
        c.password("tcs1", temp).andExpect(jsonPath("$.next").value("TWO_FACTOR"));   // 2단계 인증은 그대로
        c.code(now(b.secret, 1)).andExpect(jsonPath("$.next").value("CHANGE_PASSWORD"));
        c.post_("/auth/password", "{\"newPassword\":\"" + PW + "\"}").andExpect(status().isOk());

        jdbc.update("UPDATE admin SET login_failure_count = 5, locked_until_at = NOW() + INTERVAL 10 MINUTE WHERE admin_id = ?", id);
        boss.post_("/accounts/" + id + "/reset-two-factor", null).andExpect(status().isOk());
        assertThat(logs("tboss")).filteredOn(l -> "EDIT".equals(l.get("admin_task_code"))).hasSize(2)   // 누구를 초기화했는지 남음(조건 268)
                .allMatch(l -> "ADMIN".equals(l.get("data_subject_type_code")) && l.get("data_subject_id").equals(id));
        c.get_("/auth/me").andExpect(status().isUnauthorized());
        new Browser().login("tcs1");
    }

    // ───────── 역할과 권한 ─────────

    @Test
    void 역할의_권한을_바꾸면_바로_적용되고_달라진_것마다_이력_1줄() throws Exception {
        Browser boss = full("tboss");
        admin("tcs1", CS, false);
        Browser b = new Browser().login("tcs1");
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", hasItem("PAYMENT:VIEW")));
        List<Long> ids = jdbc.queryForList("SELECT admin_permission_id FROM admin_role_permission WHERE admin_role_id = 3", Long.class);
        long paymentView = 17, adminView = 37, adminEdit = 38;
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM admin_permission_change_history WHERE target_admin_role_id = 3", Integer.class);
        ids.remove(paymentView);
        ids.add(adminView);
        boss.put_("/roles/3/permissions", "{\"permissionIds\":" + ids + ",\"reason\":\"시험\"}").andExpect(jsonPath("$.changed").value(2));
        boss.put_("/roles/3/permissions", "{\"permissionIds\":" + ids + "}").andExpect(jsonPath("$.changed").value(0));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_permission_change_history WHERE target_admin_role_id = 3", Integer.class)).isEqualTo(before + 2);
        b.get_("/auth/me").andExpect(jsonPath("$.permissions", not(hasItem("PAYMENT:VIEW"))));
        b.get_("/roles").andExpect(status().isOk());   // 관리자 보기를 받음
        b.put_("/roles/3/permissions", "{\"permissionIds\":[]}").andExpect(status().isForbidden());

        ids.add(adminEdit);
        boss.put_("/roles/3/permissions", "{\"permissionIds\":" + ids + "}").andExpect(jsonPath("$.code").value("FULL_ONLY_PERMISSION"));
        boss.put_("/roles/1/permissions", "{\"permissionIds\":[]}").andExpect(jsonPath("$.code").value("FULL_ROLE"));
        boss.put_("/roles/3/used", "{\"used\":false}").andExpect(jsonPath("$.code").value("ROLE_IN_USE"));
        jdbc.update("UPDATE admin SET admin_status_code = 'SUSPENDED', admin_suspended_at = NOW() WHERE admin_id IN (SELECT admin_id FROM admin_role_assignment WHERE admin_role_id = 3)");
        boss.put_("/roles/3/used", "{\"used\":false}").andExpect(status().isOk());
        boss.post_("/accounts", "{\"loginId\":\"tnew\",\"name\":\"새사람\",\"roleIds\":[3]}").andExpect(jsonPath("$.code").value("INVALID_ROLE"));
    }

    @Test
    void 모든_관리자_API에_권한이_적혀_있음() {
        var missing = mappings.getHandlerMethods().entrySet().stream()
                .filter(e -> e.getKey().getPatternValues().stream().anyMatch(p -> p.startsWith("/api/admin")))
                .filter(e -> e.getValue().getBeanType() != AdminAuthController.class && !e.getValue().hasMethodAnnotation(AdminApi.class))
                // AI 도우미는 도구 하나마다 AdminGate를 지남(AgentFlowTest가 권한·접속기록을 확인). 대화 전체를 한 트랜잭션으로 묶지 않으려고 뺌 ◆
                .filter(e -> e.getValue().getBeanType() != com.shoppingmall.agent.AdminAgentController.class).toList();
        assertThat(missing).isEmpty();
    }

    // ───────── 접속기록 ─────────

    @Test
    void 조회하면_조건과_수가_기록되고_조건으로_찾을_수_있음() throws Exception {
        Browser boss = full("tboss");
        String period = "from=" + LocalDate.now() + "&to=" + LocalDate.now();
        boss.get_("/access-logs?" + period + "&task=LOGIN&adminLoginId=tboss").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.rows[0].enteredLoginId").value("tboss"));
        var log = logs("tboss").get(1);
        assertThat(log).containsEntry("admin_task_code", "VIEW").containsEntry("admin_menu_code", "ADMIN").containsEntry("target_quantity", 1);
        assertThat((String) log.get("lookup_condition_content")).contains("작업 LOGIN").contains("관리자 tboss");
        boss.get_("/access-logs?" + period + "&task=HACK").andExpect(jsonPath("$.code").value("INVALID_CODE"));
        boss.get_("/access-logs?from=2026-12-02&to=2026-12-01").andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
        boss.get_("/access-logs?from=2026-12-16&to=2026-12-16&subjectType=ARCHIVE&subjectId=8").andExpect(jsonPath("$.rows[0].adminLoginId").value("manager03"));
        boss.get_("/permission-history?from=2024-03-01&to=2024-03-31&targetLoginId=product06").andExpect(jsonPath("$.total").value(2))   // 옛 역할 변경 1줄을 V40이 더함·뺌 2줄로
                .andExpect(jsonPath("$.rows[*].typeCode", org.hamcrest.Matchers.containsInAnyOrder("ROLE_ADD", "ROLE_REMOVE")))
                .andExpect(jsonPath("$.rows[*].targetRoleName", org.hamcrest.Matchers.containsInAnyOrder("상품", "출고")));
    }

    @Test
    void 분리보관은_전체관리만_사유를_적어야_열리고_기록됨() throws Exception {
        Browser boss = full("tboss");
        admin("tcs1", CS, false);
        String number = jdbc.queryForObject("SELECT order_number FROM orders WHERE order_id = 8", String.class);
        String ok = "{\"orderNumber\":\"" + number + "\",\"reason\":\"분쟁 문의 확인\"}";
        new Browser().login("tcs1").post_("/archived-orders/open", ok).andExpect(status().isForbidden());
        boss.get_("/access-logs?from=" + LocalDate.now() + "&to=" + LocalDate.now() + "&deniedOnly=true&adminLoginId=tcs1").andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.rows[0].denied").value(true)).andExpect(jsonPath("$.rows[0].menuCode").value("ORDER"));
        boss.post_("/archived-orders/open", "{\"orderNumber\":\"" + number + "\",\"reason\":\"  \"}").andExpect(jsonPath("$.code").value("VIEW_REASON_REQUIRED"));
        boss.post_("/archived-orders/open", ok.replace(number, "NOPE")).andExpect(status().isNotFound());
        assertThat(logs("tboss")).hasSize(2);   // 로그인과 접속기록 조회만
        boss.post_("/archived-orders/open", ok).andExpect(status().isOk()).andExpect(jsonPath("$.ordererName", not(startsWith("v1:"))))
                .andExpect(jsonPath("$.deliveries[0].recipientName", not(startsWith("v1:"))))
                .andExpect(jsonPath("$.retentionUntilDate").value(jdbc.queryForObject(   // 시차 때문에 하루 이르게 보이지 않게
                        "SELECT DATE_FORMAT(retention_until_date, '%Y-%m-%d') FROM order_archive WHERE order_id = 8", String.class)));
        assertThat(logs("tboss").get(2)).containsEntry("data_subject_type_code", "ARCHIVE").containsEntry("data_subject_id", 8L)
                .containsEntry("view_reason", "분쟁 문의 확인").containsEntry("admin_menu_code", "ORDER");
    }

    @Test
    void 평소_서버_계정은_기록을_고치거나_지울_수_없고_표도_못_바꿈() {
        for (String sql : List.of("UPDATE admin_access_log SET view_reason = 'x' WHERE admin_access_log_id = -1", "DELETE FROM admin_access_log WHERE admin_access_log_id = -1",
                "UPDATE admin_permission_change_history SET permission_change_reason = 'x' WHERE worker_id = -1",
                "DELETE FROM admin_permission_change_history WHERE worker_id = -1", "DROP TABLE admin_access_log", "TRUNCATE TABLE admin_access_log"))
            assertThatThrownBy(() -> jdbc.execute(sql)).as(sql).rootCause().hasMessageContaining("denied");
    }

    // ───────── 자동 정리 ─────────

    @Test
    void 삭제용_계정은_기록_표_2개의_기한_지난_줄만_다룸() {
        var c = new JdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "shop_cleaner", cleanerPassword));
        for (String table : List.of("admin_access_log", "admin_permission_change_history"))
            assertThat(c.update("DELETE FROM " + table + " WHERE created_by = -1")).isZero();
        for (String sql : List.of("SELECT COUNT(*) FROM admin", "SELECT COUNT(*) FROM member", "UPDATE admin_access_log SET view_reason = 'x' WHERE created_by = -1"))
            assertThatThrownBy(() -> c.execute(sql)).as(sql).rootCause().hasMessageContaining("denied");
    }

    @Test
    void 중지_3년_뒤_이름을_지우고_기록은_기한_뒤_삭제() throws Exception {
        // 더하기·지우기를 모두 할 수 있는 계정의 트랜잭션 하나에서 해 보고 되돌림
        try (var con = DriverManager.getConnection(url, "shop_migrate", migratePassword)) {
            con.setAutoCommit(false);
            JdbcTemplate db = new JdbcTemplate(new SingleConnectionDataSource(con, true));
            for (String id : List.of("told", "trecent", "tback"))
                db.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, admin_status_code, "
                        + "two_factor_secret, two_factor_created_at, two_factor_last_used_step) VALUES (?, '김시험', 'x', NOW(), ?, 'v1:x', NOW(), 1)", id, "ACTIVE");
            Map<String, Long> ids = new java.util.HashMap<>();
            db.query("SELECT admin_login_identifier, admin_id FROM admin WHERE admin_login_identifier IN ('told','trecent','tback')", rs -> { ids.put(rs.getString(1), rs.getLong(2)); });
            for (var e : Map.of("told", "3 YEAR - INTERVAL 1 DAY", "trecent", "3 YEAR + INTERVAL 1 DAY", "tback", "4 YEAR").entrySet())
                db.update("INSERT INTO admin_permission_change_history (permission_change_type_code, target_admin_id, permission_changed_at, worker_id) "
                        + "VALUES ('SUSPEND', ?, NOW() - INTERVAL " + e.getValue() + ", 1)", ids.get(e.getKey()));
            for (String at : List.of("2 YEAR - INTERVAL 1 DAY", "2 YEAR + INTERVAL 1 DAY"))
                db.update("INSERT INTO admin_access_log (entered_login_identifier, accessed_at, access_ip_address, admin_task_code) VALUES ('tcleaner', NOW() - INTERVAL " + at
                        + ", '127.0.0.1', 'LOGIN_FAIL')");
            String suspended = "SELECT COUNT(*) FROM admin_permission_change_history WHERE target_admin_id = ?";

            for (var e : Map.of("told", "3 YEAR - INTERVAL 1 DAY", "trecent", "3 YEAR + INTERVAL 1 DAY").entrySet())
                db.update("UPDATE admin SET admin_status_code = 'SUSPENDED', admin_suspended_at = NOW() - INTERVAL " + e.getValue() + " WHERE admin_id = ?", ids.get(e.getKey()));

            // 중지 이력이 먼저 지워져도 중지일시로 이름을 지움(D284)
            AdminRecordCleaner.deleteExpired(db);
            assertThat(db.queryForObject(suspended, Integer.class, ids.get("told"))).isZero();
            assertThat(db.queryForObject(suspended, Integer.class, ids.get("trecent"))).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE entered_login_identifier = 'tcleaner'", Integer.class)).isEqualTo(1);

            new AdminRecordCleaner(db, url, cleanerPassword).removeNames();
            assertThat(db.queryForMap("SELECT admin_name, two_factor_secret, personal_data_removed_at IS NOT NULL AS r FROM admin WHERE admin_id = ?", ids.get("told")))
                    .containsEntry("admin_name", "퇴사자").containsEntry("two_factor_secret", null).containsEntry("r", 1L);
            assertThat(db.queryForObject("SELECT admin_name FROM admin WHERE admin_id = ?", String.class, ids.get("trecent"))).isEqualTo("김시험");
            assertThat(db.queryForObject("SELECT admin_name FROM admin WHERE admin_id = ?", String.class, ids.get("tback"))).isEqualTo("김시험");
            assertThat(db.queryForObject(suspended, Integer.class, ids.get("told"))).isZero();
            con.rollback();
        }
        // 삭제용 계정은 지우기만 되고 더하기는 안 됨
        JdbcTemplate c = new JdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "shop_cleaner", cleanerPassword));
        assertThat(c.update("DELETE FROM admin_access_log WHERE admin_access_log_id = -1")).isZero();
        assertThatThrownBy(() -> c.update("INSERT INTO admin_access_log (entered_login_identifier, access_ip_address, admin_task_code) VALUES ('x','x','LOGIN_FAIL')"))
                .rootCause().hasMessageContaining("denied");
        assertThatThrownBy(() -> c.queryForList("SELECT * FROM member")).rootCause().hasMessageContaining("denied");
    }

    @Test
    void 관리자가_있으면_첫_관리자를_만들지_않음() {
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM admin", Integer.class);
        org.springframework.test.util.ReflectionTestUtils.setField(firstAdmin, "loginId", "hacker01");
        try {
            firstAdmin.run(null);
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(firstAdmin, "loginId", "");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin", Integer.class)).isEqualTo(before);
    }
}
