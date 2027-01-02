package com.shoppingmall.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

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

/** 스스로 도는 운영 점검: 다섯 점검이 끝까지 도는지, DB에 쓰지 않는지, 볼 권한이 있는 점검만 보이는지, 실행 요청의 앞단 검사 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OpsWatchTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired OpsWatch watch;
    @Autowired OperationsRunner runner;

    MockHttpSession admin = new MockHttpSession();

    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        call(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(call(get("/api/admin/auth/two-factor/setup"), null).andReturn().getResponse().getContentAsString(), "$.secret");
        call(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    ResultActions call(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    @Test
    void 시험_중에는_스스로_돌지_않고_직접_돌리면_다섯_점검이_끝까지_돎() throws Exception {
        assertThat(watch.enabled()).isFalse();
        long runs = jdbc.queryForObject("SELECT COUNT(*) FROM agent_run", Long.class);
        long findings = jdbc.queryForObject("SELECT COUNT(*) FROM agent_finding", Long.class);
        watch.runOnce(LocalDateTime.now());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_run", Long.class)).isEqualTo(runs);          // 실행 기록 표에 쓰지 않음
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_finding", Long.class)).isEqualTo(findings);
        admin("watch01", 1);
        String body = call(get("/api/admin/ops-watch"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.checks.length()").value(5))
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(body, "$.checks[*].code");
        assertThat(codes).containsExactly("RECONCILE", "SECURITY", "GOVERNANCE", "PRIVACY", "INCIDENT");
        List<String> states = JsonPath.read(body, "$.checks[*].status");
        assertThat(states).allMatch(s -> s.equals("OK") || s.equals("FOUND"));     // ERROR·WAITING 없음
        assertThat((String) JsonPath.read(body, "$.checks[0].scope")).startsWith("오늘 주문 ");
        List<Integer> shown = JsonPath.read(body, "$.checks[*].findings.length()");
        assertThat(shown).allMatch(n -> n <= 5);
    }

    @Test
    void 로그인하지_않으면_못_보고_볼_권한이_없는_점검은_빠짐() throws Exception {
        mvc.perform(get("/api/admin/ops-watch")).andExpect(status().isUnauthorized());
        watch.runOnce(LocalDateTime.now());
        admin("watch02", 2);      // 상품 역할
        var r = call(get("/api/admin/ops-watch"), null);
        int code = r.andReturn().getResponse().getStatus();
        if (code == 200) {        // 관리자 메뉴를 볼 수 있더라도 주문·결제·회원 권한이 모두 있어야 하는 점검은 안 보임
            List<String> codes = JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.checks[*].code");
            assertThat(codes).doesNotContain("RECONCILE", "INCIDENT", "PRIVACY");
        } else {
            assertThat(code).isEqualTo(403);
        }
    }

    @Test
    void 연결_한_장은_채팅_두_개와_도구_이름만_싣고_넣은_값은_싣지_않음() throws Exception {
        mvc.perform(get("/api/admin/agent-link")).andExpect(status().isUnauthorized());
        admin("watch04", 1);
        String body = call(get("/api/admin/agent-link"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").isString())
                .andExpect(jsonPath("$.model").value("claude-haiku-5-5"))
                .andExpect(jsonPath("$.assistants.length()").value(2))
                .andExpect(jsonPath("$.assistants[0].tools.length()").value(CustomerTools.SPECS.size()))
                .andExpect(jsonPath("$.assistants[1].tools.length()").value(AdminTools.SPECS.size()))
                .andExpect(jsonPath("$.assistants[1].tools[?(@.name=='adjust_points')].approval").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("\"input", "\"result", "\"findings\"", "memberId", "adminId", "evidence");   // 도구 이름 ops_findings는 있어도 됨
    }

    long run(long adminId, String status, String createdAt) {
        jdbc.update("INSERT INTO agent_run(agent_code,agent_run_status_code,created_by,created_at) VALUES ('SECURITY',?,?,COALESCE(?,NOW()))", status, adminId, createdAt);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @Test
    void 서버가_켜지기_전에_시작해_남은_실행만_사유와_함께_FAILED로_닫음() throws Exception {
        admin("watch05", 1);
        long me = jdbc.queryForObject("SELECT admin_id FROM admin WHERE admin_login_identifier='watch05'", Long.class);
        long old = run(me, "RUNNING", "2020-01-01 00:00:00"), fresh = run(me, "RUNNING", null), done = run(me, "DONE", "2020-01-01 00:00:00");
        runner.closeLost();
        assertThat(jdbc.queryForObject("SELECT agent_run_status_code FROM agent_run WHERE agent_run_id=?", String.class, old)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT agent_run_result FROM agent_run WHERE agent_run_id=?", String.class, old)).contains("서버가 꺼져 끝내지 못했습니다");
        assertThat(jdbc.queryForObject("SELECT agent_run_status_code FROM agent_run WHERE agent_run_id=?", String.class, fresh)).isEqualTo("RUNNING");   // 지금 도는 것은 그대로
        assertThat(jdbc.queryForObject("SELECT agent_run_status_code FROM agent_run WHERE agent_run_id=?", String.class, done)).isEqualTo("DONE");
    }

    @Test
    void 같은_발견이_여러_실행에서_나오면_한_줄로_묶고_횟수를_붙임() throws Exception {
        admin("watch06", 1);
        long me = jdbc.queryForObject("SELECT admin_id FROM admin WHERE admin_login_identifier='watch06'", Long.class);
        for (int i = 0; i < 3; i++)
            jdbc.update("INSERT INTO agent_finding(agent_run_id,order_id,agent_finding_code,agent_severity_code,agent_finding_evidence,agent_recommendation) "
                    + "VALUES (?,NULL,'RATE','HIGH','1분에 12번','접속 기록 확인')", run(me, "DONE", null));
        jdbc.update("INSERT INTO agent_finding(agent_run_id,order_id,agent_finding_code,agent_severity_code,agent_finding_evidence,agent_recommendation) "
                + "VALUES (?,NULL,'RATE','HIGH','1분에 30번','접속 기록 확인')", run(me, "DONE", null));      // 근거가 다르면 다른 줄
        call(get("/api/admin/incidents"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.evidence=='1분에 12번')].times").value(3))
                .andExpect(jsonPath("$[?(@.evidence=='1분에 30번')].times").value(1));
    }

    @Test
    void 없는_주문과_없는_시나리오와_잘못된_기간은_실행을_만들기_전에_거절함() throws Exception {
        admin("watch03", 1);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM agent_run", Long.class);
        long missing = jdbc.queryForObject("SELECT COALESCE(MAX(order_id),0)+1000 FROM orders", Long.class);
        call(post("/api/admin/agents/RECONCILE/runs"), "{\"orderId\":" + missing + "}").andExpect(status().isNotFound());
        call(post("/api/admin/agents/RELEASE/runs"), "{\"scenario\":\"NOSUCH\"}").andExpect(status().isBadRequest());
        call(post("/api/admin/agents/SECURITY/runs"), "{\"scenario\":\"NOSUCH\"}").andExpect(status().isBadRequest());
        call(post("/api/admin/agents/RECONCILE/runs"), "{\"days\":-1}").andExpect(status().isBadRequest());
        call(post("/api/admin/agents/PRIVACY/runs"), "{\"days\":3}").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_run", Long.class)).isEqualTo(before);
    }
}
