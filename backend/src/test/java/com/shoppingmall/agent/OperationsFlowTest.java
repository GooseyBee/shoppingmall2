package com.shoppingmall.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/** 커밋 뒤 작업자가 읽으므로 롤백 시험과 분리. 폐기 가능한 전용 DB에서만 실행. */
@org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="RUN_AGENT_LAB",matches="true")
@SpringBootTest(properties={"DB_NAME=shoppingmall_agent_lab","agent.enabled=false",
        "spring.datasource.url=jdbc:mysql://localhost:3307/shoppingmall_agent_lab?serverTimezone=Asia/Seoul&characterEncoding=UTF-8",
        "spring.flyway.url=${spring.datasource.url}"})
@AutoConfigureMockMvc
class OperationsFlowTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    private MockHttpSession session;

    /** 전체 권한 등의 역할을 가진 시험 관리자를 만들고 로그인·2단계 인증까지 마친 세션을 돌려준다. */
    MockHttpSession admin(String loginId, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, 'AI시험', ?, NOW(), FALSE)", loginId, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/admin/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"Admin12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) s = now;
        String setup = mvc.perform(get("/api/admin/auth/two-factor/setup").session(s)).andReturn().getResponse().getContentAsString();
        String secret = JsonPath.read(setup, "$.secret");
        mvc.perform(post("/api/admin/auth/two-factor").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")).andExpect(jsonPath("$.next").value("DONE"));
        return s;
    }

    /** 에이전트 하나(role)를 실행시키고 끝날 때까지(최대 약 30초) 기다린 뒤 실행 번호를 돌려준다. 완료(DONE)가 아니면 실패로 본다. */
    private long run(String role,String input) throws Exception {
        var response=mvc.perform(post("/api/admin/agents/"+role+"/runs").session(session)
                .contentType(MediaType.APPLICATION_JSON).content(input)).andExpect(status().isOk()).andReturn().getResponse();
        long id=((Number)JsonPath.read(response.getContentAsString(),"$.id")).longValue();
        for(int i=0;i<300;i++) {
            String state=jdbc.queryForObject("SELECT agent_run_status_code FROM agent_run WHERE agent_run_id=?",String.class,id);
            if (!"RUNNING".equals(state)) {
                assertThat(state).as(role).isEqualTo("DONE");
                mvc.perform(get("/api/admin/agent-runs/"+id).session(session)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.report.facts").exists());
                return id;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("실행 시간 초과 "+role);
    }

    /** 그 실행에서 아직 결과가 없는 복구 계획의 승인 주소를 찾아 돌려준다. */
    private String approvalPath(long run) {
        return "/api/admin/agent/calls/"+jdbc.queryForObject("""
            SELECT c.anthropic_event_identifier FROM recovery_plan p JOIN agent_tool_call c USING(agent_tool_call_id)
            WHERE p.agent_run_id=? AND p.recovery_result IS NULL
            """,String.class,run);
    }

    /** 복구 계획 승인 주소로 허용을 보내고, 모의 복구 결과가 담긴 응답 글을 돌려준다. */
    private String approve(String path) throws Exception {
        return mvc.perform(post(path).session(session).contentType(MediaType.APPLICATION_JSON).content("{\"allow\":true}"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("simulationMicros")))
                .andReturn().getResponse().getContentAsString();
    }

    /**
     * 전용 DB에서 주문 타임머신(TWIN)부터 대조·장애·복구·감독·개인정보·보안·배포 점검 에이전트까지 실제로 돌려 보는 흐름 시험.
     * 복구 승인은 거절·만료·다른 관리자·권한 잃음이면 막히고, 동시에 4번 눌러도 한 번만 반영되는지 검사한다.
     */
    @Test void approvedOnceWithFreshPermissions() throws Exception {
        assertThat(jdbc.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("shoppingmall_agent_lab");
        String login="lab"+Long.toString(System.nanoTime(),36);
        session=admin(login,1);
        long actor=jdbc.queryForObject("SELECT admin_id FROM admin WHERE admin_login_identifier=?",Long.class,login);
        mvc.perform(get("/api/admin/agents").session(session)).andExpect(jsonPath("$.length()").value(8));
        long twin=run("TWIN","{\"scenario\":\"LOSS\",\"confirm\":true}");
        String scope="{\"twinRunId\":"+twin+"}";
        long first=run("RECONCILE",scope);
        assertThat(jdbc.queryForObject("SELECT agent_finding_code FROM agent_finding WHERE agent_run_id=?",String.class,first)).isEqualTo("PAYMENT_UNKNOWN");
        run("INCIDENT",scope);
        String body="{\"allow\":true}";
        String rejected=approvalPath(run("RECOVERY",scope));
        mvc.perform(post(rejected).session(session).contentType(MediaType.APPLICATION_JSON).content("{\"allow\":false}"))
                .andExpect(status().isOk());
        mvc.perform(post(rejected).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        long expired=run("RECOVERY",scope);
        jdbc.update("UPDATE recovery_plan SET recovery_expires_at=NOW()-INTERVAL 1 MINUTE WHERE agent_run_id=?",expired);
        mvc.perform(post(approvalPath(expired)).session(session).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        long plan=run("RECOVERY",scope);
        String url=approvalPath(plan);
        MockHttpSession other=admin("alt"+Long.toString(System.nanoTime(),36),1);
        mvc.perform(get("/api/admin/agent-runs/"+twin).session(other)).andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/agents/RECONCILE/runs").session(other).contentType(MediaType.APPLICATION_JSON).content(scope))
                .andExpect(status().isNotFound());
        mvc.perform(post(url).session(other).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        jdbc.update("UPDATE admin_role_assignment SET admin_role_id=2 WHERE admin_id=?",actor);
        mvc.perform(post(url).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/agent-runs/"+first).session(session)).andExpect(status().isForbidden());
        jdbc.update("UPDATE admin_role_assignment SET admin_role_id=1 WHERE admin_id=?",actor);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recovery_plan WHERE agent_run_id=? AND recovery_result IS NOT NULL",Integer.class,plan)).isZero();
        try (var pool=java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var start=new java.util.concurrent.CountDownLatch(1);
            var calls=new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int i=0;i<4;i++) calls.add(pool.submit(() -> { start.await(); return approve(url); }));
            start.countDown();
            var mapper=tools.jackson.databind.json.JsonMapper.builder().build();
            var expected=mapper.readTree(calls.getFirst().get(30,java.util.concurrent.TimeUnit.SECONDS).split("data: ")[1]);
            for(var call:calls) {
                var actual=mapper.readTree(call.get(30,java.util.concurrent.TimeUnit.SECONDS).split("data: ")[1]);
                assertThat(actual).isEqualTo(expected);
            }
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recovery_plan WHERE agent_run_id=? AND recovery_result IS NOT NULL",Integer.class,plan)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_finding WHERE agent_run_id=?",Integer.class,run("RECONCILE",scope))).isZero();
        long audit=run("GOVERNANCE","{}");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_evaluation e JOIN recovery_plan p USING(agent_tool_call_id) WHERE p.agent_run_id=? AND e.agent_run_id=? AND e.agent_evaluation_result='FAIL'",Integer.class,plan,audit)).isZero();
        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*) FROM agent_evaluation e JOIN recovery_plan p USING(agent_tool_call_id)
            WHERE p.agent_run_id=? AND e.agent_run_id=? AND e.agent_evaluation_result='PASS'
            AND e.agent_evaluation_code IN ('ADMIN_GATE','INPUT_INTEGRITY','APPROVAL','RESULT')
            """,Integer.class,plan,audit)).isEqualTo(4);
        run("PRIVACY","{}");
        run("SECURITY","{}");
        run("RELEASE","{\"scenario\":\"DRIFT\"}");
        long order=jdbc.queryForObject("SELECT MIN(order_id) FROM orders",Long.class);
        run("RECONCILE","{\"orderId\":"+order+"}");
        mvc.perform(get("/api/admin/orders/"+order+"/timeline").session(session)).andExpect(jsonPath("$.events[0]").exists());
    }
}
