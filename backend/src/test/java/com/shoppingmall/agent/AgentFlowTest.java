package com.shoppingmall.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.anthropic.core.ObjectMappers;
import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/**
 * AI 에이전트 흐름 시험(에이전트 구현 플랜 '검증'). Anthropic에는 닿지 않음: 창구를 대본대로 일을 흘려 주는 가짜로 바꿔 끼움(돈 안 듦).
 * 확인: 남의 주문은 못 봄, 승인 전엔 실행 안 함, 서버가 처리한 허락만 실행, deny는 실행 안 함, 다시 받아도 한 번만 실행,
 * 관리자 권한 없으면 거절 + 접속기록, 동의·하루 한도.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AgentFlowTest {

    /** follow 한 번마다 대본 하나를 꺼내 흘려 줌. 보낸 말·결과·승인은 적어 둠 */
    static class ScriptedGateway implements AgentGateway {
        final Deque<List<AgentEvent>> scripts = new ArrayDeque<>();
        final List<String> messages = new ArrayList<>(), results = new ArrayList<>(), confirms = new ArrayList<>();
        int sessions;

        /** 바깥에 닿지 않고 시험용 세션 번호를 만들어 돌려줌 */
        @Override public String startSession(String agentId, String title) { return "sesn_test_" + System.nanoTime() + "_" + (++sessions); }

        /** 대본 하나를 꺼내 그 안의 이벤트를 차례로 흘려 줌(받는 쪽이 그만하라고 하면 멈춤) */
        @Override public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
            afterOpen.run();
            for (AgentEvent e : scripts.isEmpty() ? List.<AgentEvent>of() : scripts.poll()) if (!onEvent.test(e)) return;
        }

        /** 손님이 보낸 말을 적어 둠 */
        @Override public void sendUserMessage(String sessionId, String text) { messages.add(text); }

        /** 도구 실행 결과를 "번호 OK/ERROR 내용" 모양으로 적어 둠 */
        @Override public void sendToolResult(String sessionId, String id, String text, boolean isError) { results.add(id + (isError ? " ERROR " : " OK ") + text); }

        /** 도구 승인 결과를 "번호 allow/deny" 모양으로 적어 둠 */
        @Override public void confirmTool(String sessionId, String id, boolean allow) { confirms.add(id + (allow ? " allow" : " deny")); }

        /** 세션 지우기. 가짜라 아무것도 하지 않음 */
        @Override public void deleteSession(String sessionId) { }
    }

    /** 시험 동안 진짜 창구 대신 대본 창구와 시험용 에이전트 설정을 쓰게 하는 설정 */
    @TestConfiguration
    static class Fake {
        /** 대본대로 흘려 주는 가짜 창구를 진짜 대신 쓰도록 우선(@Primary) 등록함 */
        @Bean @Primary ScriptedGateway scriptedGateway() { return new ScriptedGateway(); }

        /** AI 상담을 켠 시험용 설정(에이전트·환경 번호)을 우선 등록함 */
        @Bean @Primary AgentConfig.AgentSettings testAgentSettings() { return new AgentConfig.AgentSettings(true, "agent_c", "agent_a", "env_test"); }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ScriptedGateway gw;
    @Autowired PasswordEncoder encoder;

    MockHttpSession session = new MockHttpSession();
    long me;

    /** 시험마다 대본과 적어 둔 말·결과·승인을 비움 */
    @BeforeEach
    void reset() {
        gw.scripts.clear(); gw.messages.clear(); gw.results.clear(); gw.confirms.clear();
    }

    /** 손님 user01로 로그인하고 그 회원 번호를 me에 넣음 */
    void loginMember() throws Exception {
        var r = mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"user01\",\"password\":\"Test12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) session = now;
        me = jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user01'", Long.class);
    }

    /** 상담 주소(base)로 동의와 함께 말을 보내고 응답(이벤트 흐름 글)을 돌려줌 */
    String say(String base, String text) throws Exception {
        return mvc.perform(post(base + "/messages").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\",\"consent\":true}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** 기다리는 도구 호출 하나를 허락하거나 거절하고 응답 글을 돌려줌 */
    String decide(String base, String eventId, boolean allow) throws Exception {
        return mvc.perform(post(base + "/calls/" + eventId).session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"allow\":" + allow + "}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** Anthropic 이벤트 번호로 도구 호출의 지금 상태 코드를 DB에서 읽어 돌려줌 */
    String callStatus(String eventId) {
        return jdbc.queryForObject("SELECT agent_tool_call_status_code FROM agent_tool_call WHERE anthropic_event_identifier = ?", String.class, eventId);
    }

    /** 차례가 끝났다(end_turn)는 멈춤 이벤트를 만들어 돌려줌 */
    static AgentEvent end() { return AgentEvent.idle("sevt_idle", "end_turn"); }

    /** 우리 응답(승인)을 기다린다(requires_action)는 멈춤 이벤트를 만들어 돌려줌 */
    static AgentEvent waiting() { return AgentEvent.idle("sevt_wait", "requires_action"); }

    /** 겹치지 않는 시험용 이벤트 번호를 만들어 돌려줌 */
    static String id(String name) { return "sevt_" + name + "_" + System.nanoTime(); }

    /** 도구 입력에 남의 회원 번호·주문 번호를 넣어도 내 주문만 보이고, 남의 주문 조회는 실패해야 함 */
    @Test
    void 도구_입력에_남의_회원번호와_주문번호를_넣어도_내_것만_봄() throws Exception {
        loginMember();
        String other = jdbc.queryForObject("SELECT order_number FROM orders WHERE member_id IS NOT NULL AND member_id <> ? LIMIT 1", String.class, me);
        long otherMember = jdbc.queryForObject("SELECT member_id FROM orders WHERE order_number = ?", Long.class, other);
        String a = id("mine"), b = id("other");
        gw.scripts.add(List.of(
                AgentEvent.toolUse(a, "my_orders", "{\"member_id\":" + otherMember + "}", "allow"),
                AgentEvent.toolUse(b, "order_status", "{\"order_number\":\"" + other + "\",\"member_id\":" + otherMember + "}", "allow"),
                AgentEvent.message("sevt_m", "확인했습니다"), end()));

        String out = say("/api/agent", "내 주문 보여줘");

        assertThat(out).contains("event: message").contains("확인했습니다").contains("event: done");
        List<String> mine = jdbc.queryForList("SELECT order_number FROM orders WHERE member_id = ?", String.class, me);
        String r1 = gw.results.get(0);
        assertThat(r1).startsWith(a + " OK ").doesNotContain(other);
        List<String> shown = JsonPath.read(r1.substring(r1.indexOf('[')), "$[*].order_number");
        assertThat(mine).containsAll(shown);
        assertThat(gw.results.get(1)).startsWith(b + " ERROR ").contains("주문을 찾을 수 없습니다");
        assertThat(callStatus(b)).isEqualTo("FAILED");
    }

    /** 바꾸는 도구(1:1 문의)는 승인 전에 실행하지 않고 승인 카드가 다시 보이며, 거절하면 끝까지 실행하지 않고 같은 카드를 또 눌러도 409여야 함 */
    @Test
    void 바꾸는_도구는_승인_전엔_실행하지_않고_거절하면_끝까지_실행하지_않음() throws Exception {
        loginMember();
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM consultation WHERE member_id = ?", Integer.class, me);
        String c = id("ask");
        gw.scripts.add(List.of(AgentEvent.toolUse(c, "ask_one_to_one", "{\"title\":\"사이즈 문의\",\"content\":\"M이 맞을까요\"}", "ask"), waiting()));

        String out = say("/api/agent", "문의 남겨줘");

        assertThat(out).contains("event: approval").contains("1:1 문의를 남깁니다: 사이즈 문의").contains("event: waiting");
        assertThat(callStatus(c)).isEqualTo("ASKED");
        assertThat(gw.results).isEmpty();
        // 화면을 다시 열면 기다리는 카드가 다시 보임
        mvc.perform(get("/api/agent/status").session(session)).andExpect(jsonPath("$.pending[0].eventId").value(c));

        gw.scripts.add(List.of(AgentEvent.confirmation("sevt_cf", c, false, true), AgentEvent.message("sevt_m", "남기지 않을게요"), end()));
        decide("/api/agent", c, false);

        assertThat(gw.confirms).containsExactly(c + " deny");
        assertThat(callStatus(c)).isEqualTo("REJECTED");
        assertThat(gw.results).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM consultation WHERE member_id = ?", Integer.class, me)).isEqualTo(before);
        // 같은 카드를 또 눌러도 다시 처리하지 않음
        mvc.perform(post("/api/agent/calls/" + c).session(session).contentType(MediaType.APPLICATION_JSON).content("{\"allow\":true}"))
                .andExpect(status().isConflict());
    }

    /** 허락은 서버가 처리했다고 보인 뒤에만 실행하고, 같은 허락이나 같은 호출을 다시 받아도 한 번만 실행해야 함 */
    @Test
    void 허락은_서버가_처리했다고_보인_뒤에만_한_번_실행() throws Exception {
        loginMember();
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM consultation WHERE member_id = ?", Integer.class, me);
        String c = id("ask");
        gw.scripts.add(List.of(AgentEvent.toolUse(c, "ask_one_to_one", "{\"title\":\"배송 문의\",\"content\":\"언제 오나요\"}", "ask"), waiting()));
        say("/api/agent", "문의 남겨줘");

        gw.scripts.add(List.of(
                AgentEvent.confirmation("sevt_cf1", c, true, false),   // 아직 처리 전 → 실행 안 함
                AgentEvent.confirmation("sevt_cf1", c, true, true),    // 처리됨 → 실행
                AgentEvent.confirmation("sevt_cf1", c, true, true),    // 다시 받아도 두 번 실행 안 함
                AgentEvent.toolUse(c, "ask_one_to_one", "{\"title\":\"배송 문의\",\"content\":\"언제 오나요\"}", "ask"),   // 다시 연결해 같은 호출을 또 받음
                AgentEvent.message("sevt_m", "남겼습니다"), end()));
        String out = decide("/api/agent", c, true);

        assertThat(out).contains("event: tool").contains("\"status\":\"DONE\"").doesNotContain("event: approval");
        assertThat(gw.confirms).containsExactly(c + " allow");
        assertThat(gw.results).hasSize(1);
        assertThat(gw.results.get(0)).startsWith(c + " OK ").contains("\"registered\":true");
        assertThat(callStatus(c)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM consultation WHERE member_id = ?", Integer.class, me)).isEqualTo(before + 1);
    }

    /** deny인 호출은 실행도 답도 하지 않고, 같은 조회 호출을 두 번 받아도 한 번만 실행해야 함 */
    @Test
    void deny는_실행도_답도_하지_않고_같은_호출을_다시_받아도_한_번만_실행() throws Exception {
        loginMember();
        String d = id("deny"), p = id("pol");
        gw.scripts.add(List.of(
                AgentEvent.toolUse(d, "ask_one_to_one", "{\"title\":\"x\",\"content\":\"y\"}", "deny"),
                AgentEvent.toolUse(p, "shop_policies", "{}", "allow"),
                AgentEvent.toolUse(p, "shop_policies", "{}", "allow"),
                end()));

        say("/api/agent", "배송비 얼마야");

        assertThat(callStatus(d)).isEqualTo("DENIED");
        assertThat(gw.results).hasSize(1);
        assertThat(gw.results.get(0)).startsWith(p + " OK ").contains("base_delivery_fee");
    }

    /** 처음엔 동의가 있어야 하고 로그인해야 하며, 보낸 날 기준 하루 한도를 넘으면 거절, 날이 바뀌면 다시 1부터 세야 함 */
    @Test
    void 처음엔_동의가_필요하고_하루_한도를_넘으면_거절() throws Exception {
        loginMember();
        mvc.perform(post("/api/agent/messages").session(session).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"안녕\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AGENT_CONSENT_REQUIRED"));
        mvc.perform(post("/api/agent/messages").session(new MockHttpSession()).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"안녕\",\"consent\":true}"))
                .andExpect(status().isUnauthorized());

        gw.scripts.add(List.of(end()));
        say("/api/agent", "안녕");
        // 어제 연 세션으로 오늘 30번 보냄 → 31번째는 거절(설계창 검토: 세션 시작일이 아니라 보낸 날로 셈)
        jdbc.update("UPDATE agent_session SET created_at = NOW() - INTERVAL 1 DAY, agent_daily_message_count = ? WHERE member_id = ? AND agent_message_counted_date = CURDATE()",
                AgentService.DAILY_MESSAGE_LIMIT, me);
        mvc.perform(post("/api/agent/messages").session(session).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"또\",\"consent\":true}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AGENT_DAILY_LIMIT"));
        assertThat(gw.messages).containsExactly("안녕");
        // 어제 센 30번은 오늘 한도에 들지 않음: 날이 바뀌면 1부터
        jdbc.update("UPDATE agent_session SET agent_message_counted_date = CURDATE() - INTERVAL 1 DAY WHERE member_id = ?", me);
        gw.scripts.add(List.of(end()));
        say("/api/agent", "오늘");
        assertThat(jdbc.queryForObject("SELECT agent_daily_message_count FROM agent_session WHERE member_id = ? AND agent_message_counted_date = CURDATE()", Integer.class, me)).isEqualTo(1);
    }

    /** 주어진 역할로 시험용 관리자를 만들어 로그인과 2단계 인증까지 마친 세션을 돌려줌 */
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

    /** 관리자 로그인 아이디로 관리자 번호를 찾아 돌려줌 */
    long adminId(String loginId) {
        return jdbc.queryForObject("SELECT admin_id FROM admin WHERE admin_login_identifier = ?", Long.class, loginId);
    }

    /** 그 관리자의 메뉴별 접속기록 수(거절된 것/허락된 것)를 셈 */
    int logs(long adminId, String menu, boolean denied) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE admin_id = ? AND admin_menu_code = ? AND is_access_denied = ?",
                Integer.class, adminId, menu, denied);
    }

    /** 권한 없는 관리자(상품 담당)가 주문 찾기·적립금 조정 도구를 쓰면 거절하고 거절 접속기록을 남기며, 오늘 할 일은 맡은 메뉴만 세어야 함 */
    @Test
    void 관리자_도구는_권한이_없으면_거절하고_접속기록을_남김() throws Exception {
        session = admin("aiprod", 2);   // 상품 담당: 주문·회원 권한 없음
        long a = adminId("aiprod");
        String f = id("find"), w = id("sum"), p = id("pt");
        gw.scripts.add(List.of(
                AgentEvent.toolUse(f, "find_orders", "{}", "allow"),
                AgentEvent.toolUse(w, "work_summary", "{}", "allow"), end()));

        say("/api/admin/agent", "주문 찾아줘");

        assertThat(gw.results.get(0)).startsWith(f + " ERROR ");
        assertThat(logs(a, "ORDER", true)).isEqualTo(1);
        // 오늘 할 일: 맡은 메뉴(재고)만 세고, 주문·반품은 묻지 않음(거절 기록도 더 안 생김)
        assertThat(gw.results.get(1)).startsWith(w + " OK ").contains("short_variants").doesNotContain("today_orders");
        assertThat(logs(a, "STOCK", false)).isEqualTo(2);
        assertThat(logs(a, "ORDER", true)).isEqualTo(1);

        // 적립금 조정: MEMBER:EDIT가 없으면 승인 카드를 띄우지 않고 바로 거절(제7차 점검 문제 13). 눌러 볼 카드도 없음
        gw.scripts.add(List.of(AgentEvent.toolUse(p, "adjust_points", "{\"member_login_id\":\"user01\",\"amount\":1000,\"reason\":\"보상\"}", "ask"), end()));
        String out = say("/api/admin/agent", "user01에게 1000원");
        assertThat(out).doesNotContain("event: approval").contains("권한이 없어 승인 요청을 만들지 않았습니다");
        assertThat(gw.confirms).containsExactly(p + " deny");
        assertThat(callStatus(p)).isEqualTo("DENIED");
        mvc.perform(post("/api/admin/agent/calls/" + p).session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"allow\":true}")).andExpect(status().isConflict());
        assertThat(gw.results).hasSize(2);   // 실행 결과는 더 생기지 않음
    }

    /** 권한 있는 관리자(CS 담당)는 승인 뒤 적립금을 조정할 수 있고, 주문 찾기 결과에 회원은 아이디만 보이며(받는 분·전화번호 없음) 접속기록이 남아야 함 */
    @Test
    void 권한_있는_관리자는_승인_뒤_적립금을_조정하고_회원은_아이디만_보임() throws Exception {
        session = admin("aics", 3);   // CS 담당: 주문 보기·회원 고치기
        long a = adminId("aics");
        long m = jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user01'", Long.class);
        int before = jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, m);
        String f = id("find"), p = id("pt");
        gw.scripts.add(List.of(AgentEvent.toolUse(f, "find_orders", "{\"member_login_id\":\"user01\"}", "allow"),
                AgentEvent.toolUse(p, "adjust_points", "{\"member_login_id\":\"user01\",\"amount\":1000,\"reason\":\"배송 지연 보상\"}", "ask"), waiting()));
        String out = say("/api/admin/agent", "user01 주문 보고 1000원 보상");

        assertThat(out).contains("회원 user01의 적립금을 1000원 조정합니다");
        assertThat(gw.results.get(0)).startsWith(f + " OK ").contains("user01").doesNotContain("recipient").doesNotContain("010");
        assertThat(logs(a, "ORDER", false)).isEqualTo(1);

        gw.scripts.add(List.of(AgentEvent.confirmation("sevt_c", p, true, true), end()));
        decide("/api/admin/agent", p, true);

        assertThat(gw.results.get(1)).startsWith(p + " OK ").contains("\"adjusted\":true");
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, m)).isEqualTo(before + 1000);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE admin_id = ? AND admin_menu_code = 'MEMBER' AND admin_task_code = 'EDIT' AND data_subject_id = ?",
                Integer.class, a, m)).isEqualTo(1);
    }

    /** 손님·관리자 도구 목록에서 바꾸는 도구만 사람 승인(always_ask)으로 만들어지고, 필수 입력값도 들어가야 함 */
    @Test
    void 바꾸는_도구만_사람_승인으로_만들어짐() {
        for (ToolSpec t : CustomerTools.SPECS) check(t);
        for (ToolSpec t : AdminTools.SPECS) check(t);
        assertThat(CustomerTools.SPECS.stream().filter(ToolSpec::needsApproval).map(ToolSpec::name)).containsExactlyInAnyOrder("cancel_unpaid_order", "ask_one_to_one");
        assertThat(AdminTools.SPECS.stream().filter(ToolSpec::needsApproval).map(ToolSpec::name)).containsExactly("adjust_points");
        assertThat(AdminTools.SPECS.stream().map(ToolSpec::name)).contains("aging_items", "today_sales", "screen_dwell", "screen_flow", "ops_findings");
    }

    /** 도구 하나를 Anthropic에 보낼 모양으로 바꿔 이름·승인 방식·필수 값이 들어갔는지 확인함 */
    void check(ToolSpec t) {
        String json = ObjectMappers.jsonMapper().valueToTree(AgentSetup.toParams(t)).toString();
        assertThat(json).contains("\"name\":\"" + t.name() + "\"").contains(t.needsApproval() ? "always_ask" : "always_allow");
        t.required().forEach(r -> assertThat(json).contains("\"" + r + "\""));
    }

    /** 바꾸는 도구는 Anthropic이 allow라 하거나 값이 없어도 승인 카드를 띄우고, 허락하면 우리가 한 번 실행, 거절하면 실행하지 않아야 함 */
    @Test
    void 바꾸는_도구는_Anthropic이_allow라_하거나_값이_없어도_승인_카드를_띄움() throws Exception {
        session = admin("aiguard", 3);
        long m = jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user01'", Long.class);
        int before = jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, m);
        String in = "{\"member_login_id\":\"user01\",\"amount\":500,\"reason\":\"시험\"}";
        String x = id("allowpt"), y = id("nullpt"), r = id("readnull");
        gw.scripts.add(List.of(AgentEvent.toolUse(x, "adjust_points", in, "allow"), AgentEvent.toolUse(y, "adjust_points", in, null),
                AgentEvent.toolUse(r, "stock_alerts", "{\"view\":\"ALERT\"}", null), waiting()));

        String out = say("/api/admin/agent", "user01에게 500원");

        assertThat(out.split("event: approval", -1)).hasSize(4);   // 카드 3장(조회 도구도 값이 없으면 승인)
        assertThat(callStatus(x)).isEqualTo("ASKED");
        assertThat(callStatus(y)).isEqualTo("ASKED");
        assertThat(callStatus(r)).isEqualTo("ASKED");
        assertThat(gw.results).isEmpty();

        // Anthropic은 승인을 기다리지 않으므로 승인을 보내지 않고, 허락하면 우리가 바로 한 번 실행
        gw.scripts.add(List.of(end()));
        decide("/api/admin/agent", x, true);
        assertThat(gw.confirms).isEmpty();
        assertThat(gw.results).hasSize(1);
        assertThat(gw.results.get(0)).startsWith(x + " OK ");
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, m)).isEqualTo(before + 500);

        // 거절하면 실행하지 않았다는 결과만 돌려줌
        gw.scripts.add(List.of(end()));
        decide("/api/admin/agent", y, false);
        assertThat(gw.results.get(1)).startsWith(y + " ERROR ").contains("승인하지 않아");
        assertThat(callStatus(y)).isEqualTo("REJECTED");
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, m)).isEqualTo(before + 500);
    }

    /** 지킬 권한은 Anthropic 값이 아니라 우리 도구 목록이 정해야 함(바꾸는 도구는 ask, deny는 그대로, 모르는 값은 ask) */
    @Test
    void 지킬_권한은_우리_도구_목록이_정함() {
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "cancel_unpaid_order", "allow")).isEqualTo("ask");
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "cancel_unpaid_order", null)).isEqualTo("ask");
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "cancel_unpaid_order", "deny")).isEqualTo("deny");
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "my_orders", "allow")).isEqualTo("allow");
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "my_orders", "auto")).isEqualTo("ask");
        assertThat(AgentService.enforced(AgentService.Kind.CUSTOMER, "adjust_points", "allow")).isEqualTo("allow");   // 손님 목록엔 없는 도구 → 실행해도 '쓸 수 없는 도구' 오류
        assertThat(AgentService.enforced(AgentService.Kind.ADMIN, "adjust_points", "allow")).isEqualTo("ask");
    }

    /** 조회 도구(주문 상태·상품 찾기·적립금)는 필요한 값을 채워 돌려주고 받는 분 정보는 빼며, %는 글자 그대로 찾아야 함 */
    @Test
    void 조회_도구는_필요한_값을_채워_돌려줌() throws Exception {
        loginMember();
        String paid = "20261125-7K3F9Q";   // user01의 배송 중 주문(시드)
        String o = id("os"), sp = id("sp"), pt = id("pt"), wild = id("wild");
        gw.scripts.add(List.of(
                AgentEvent.toolUse(o, "order_status", "{\"order_number\":\"" + paid + "\"}", "allow"),
                AgentEvent.toolUse(sp, "search_products", "{\"keyword\":\"진\"}", "allow"),
                AgentEvent.toolUse(pt, "my_points", "{}", "allow"),
                AgentEvent.toolUse(wild, "search_products", "{\"keyword\":\"%\"}", "allow"), end()));

        say("/api/agent", "보여줘");

        String os = gw.results.get(0);
        assertThat(os).startsWith(o + " OK ").contains("\"order_number\":\"" + paid + "\"").contains("\"items\":[{").contains("tracking_number")
                .doesNotContain("recipient").doesNotContain("01012345678");
        String found = gw.results.get(1).substring(gw.results.get(1).indexOf(' ', sp.length() + 1) + 1);
        List<Object> names = JsonPath.read(found, "$[*].name");
        assertThat(names).isNotEmpty().hasSizeLessThanOrEqualTo(5);
        assertThat(JsonPath.<List<Object>>read(found, "$[*].sale_price")).doesNotContainNull();
        assertThat(JsonPath.<List<Object>>read(found, "$[0].options")).isNotEmpty();
        assertThat(gw.results.get(2)).startsWith(pt + " OK ").contains("\"balance\"");
        assertThat(gw.results.get(3)).isEqualTo(wild + " OK []");   // %는 글자 그대로 찾음(모든 상품이 나오지 않음)
    }

    /** 입금 전 주문은 승인 뒤 AI가 취소할 수 있고, 이미 결제된 주문은 취소하지 않고 주문 상세 화면으로 안내해야 함 */
    @Test
    void 입금_전_주문은_승인_뒤_취소되고_입금된_주문은_취소하지_않음() throws Exception {
        loginMember();
        java.time.LocalDateTime now = java.time.LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?, 'AI취소시험', 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZA" + System.nanoTime() % 1000000, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')", pid, now.minusDays(1), 30000);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", pid, "ZAV" + pid);
        long vid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String placed = mvc.perform(post("/api/orders").session(session).contentType(MediaType.APPLICATION_JSON).content(
                "{\"orderRequestKey\":\"" + java.util.UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"CART\",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":" + vid
                + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String number = JsonPath.read(placed, "$.orderNumber");

        String c = id("cancel"), p = id("paid");
        gw.scripts.add(List.of(AgentEvent.toolUse(c, "cancel_unpaid_order", "{\"order_number\":\"" + number + "\",\"reason\":\"마음이 바뀜\"}", "ask"),
                AgentEvent.toolUse(p, "cancel_unpaid_order", "{\"order_number\":\"20261125-7K3F9Q\",\"reason\":\"x\"}", "ask"), waiting()));
        String asked = say("/api/agent", "취소해줘");
        // 입금된 주문은 승인 카드를 만들지 않음(2026-12-27): 카드는 입금 전 주문 1장뿐, 입금된 주문은 이유를 보이고 DENIED
        assertThat(asked.split("event: approval", -1)).hasSize(2);
        assertThat(asked).contains("입금된 주문은 상담에서 취소하지 않습니다");
        assertThat(callStatus(p)).isEqualTo("DENIED");
        assertThat(gw.confirms).containsExactly(p + " deny");
        assertThat(jdbc.queryForList("SELECT DISTINCT order_item_status_code FROM order_item oi JOIN orders o USING (order_id) WHERE o.order_number = ?", String.class, number))
                .containsExactly("PENDING");

        gw.scripts.add(List.of(AgentEvent.confirmation("sevt_c1", c, true, true), end()));
        decide("/api/agent", c, true);
        assertThat(gw.results.get(0)).startsWith(c + " OK ").contains("\"canceled\":true");
        assertThat(jdbc.queryForList("SELECT DISTINCT order_item_status_code FROM order_item oi JOIN orders o USING (order_id) WHERE o.order_number = ?", String.class, number))
                .containsExactly("CANCELED");

        mvc.perform(post("/api/agent/calls/" + p).session(session).contentType(MediaType.APPLICATION_JSON).content("{\"allow\":true}"))
                .andExpect(status().isConflict());   // 카드가 없었으니 누를 승인도 없음
        assertThat(gw.results).hasSize(1);

        // 이미 취소한 주문을 또 취소하라고 하면 카드 없이 "이미 취소된 주문"
        String again = id("again");
        gw.scripts.add(List.of(AgentEvent.toolUse(again, "cancel_unpaid_order", "{\"order_number\":\"" + number + "\",\"reason\":\"또\"}", "ask"), end()));
        assertThat(say("/api/agent", "또 취소해줘")).doesNotContain("event: approval").contains("이미 취소된 주문입니다");
        assertThat(callStatus(again)).isEqualTo("DENIED");

        // 남의 주문번호면 카드 없이 "찾을 수 없음"(있는지도 알려 주지 않음)
        String other = jdbc.queryForObject("SELECT order_number FROM orders WHERE member_id <> ? AND member_id IS NOT NULL ORDER BY order_id LIMIT 1", String.class, me);
        String o = id("other");
        gw.scripts.add(List.of(AgentEvent.toolUse(o, "cancel_unpaid_order", "{\"order_number\":\"" + other + "\",\"reason\":\"x\"}", "ask"), end()));
        assertThat(say("/api/agent", "이거 취소")).doesNotContain("event: approval").contains("주문을 찾을 수 없습니다").doesNotContain("입금된");
    }

    /** 카드를 띄운 뒤 승인 전에 주문이 결제되면, 승인해도 실행 때 다시 확인해 취소하지 않아야 함(카드 전 검사만 믿지 않음) */
    @Test
    void 카드를_띄운_뒤_결제되면_승인해도_취소하지_않음() throws Exception {
        loginMember();
        java.time.LocalDateTime now = java.time.LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) "
                + "VALUES (?, 'AI경합시험', 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')", "ZB" + System.nanoTime() % 1000000, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,?,'NONE')", pid, now.minusDays(1), 30000);
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, 10)", pid, "ZBV" + pid);
        long vid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String placed = mvc.perform(post("/api/orders").session(session).contentType(MediaType.APPLICATION_JSON).content(
                "{\"orderRequestKey\":\"" + java.util.UUID.randomUUID() + "\",\"orderChannel\":\"PC\",\"orderSource\":\"CART\",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":" + vid
                + ",\"quantity\":1}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String number = JsonPath.read(placed, "$.orderNumber");
        String c = id("race");
        gw.scripts.add(List.of(AgentEvent.toolUse(c, "cancel_unpaid_order", "{\"order_number\":\"" + number + "\",\"reason\":\"변심\"}", "ask"), waiting()));
        assertThat(say("/api/agent", "취소해줘")).contains("event: approval");

        // 승인 전에 결제가 끝났다고 침(이 시험의 트랜잭션 안에서만, 끝나면 되돌림)
        jdbc.update("UPDATE order_item oi JOIN orders o USING (order_id) SET oi.order_item_status_code = 'PAID' WHERE o.order_number = ?", number);
        gw.scripts.add(List.of(AgentEvent.confirmation("sevt_r", c, true, true), end()));
        decide("/api/agent", c, true);
        assertThat(gw.results.get(0)).startsWith(c + " ERROR ").contains("입금된 주문");
        assertThat(jdbc.queryForList("SELECT DISTINCT order_item_status_code FROM order_item oi JOIN orders o USING (order_id) WHERE o.order_number = ?", String.class, number))
                .containsExactly("PAID");
        assertThat(callStatus(c)).isEqualTo("FAILED");
    }

    /** 1:1 문의는 제목·내용 길이가 안 맞으면 카드 없이 이유를 알려 줌. 맞으면 카드 */
    @Test
    void 문의_길이가_안_맞으면_카드를_띄우지_않음() throws Exception {
        loginMember();
        String s1 = id("q1"), s2 = id("q2"), s3 = id("q3");
        gw.scripts.add(List.of(AgentEvent.toolUse(s1, "ask_one_to_one", "{\"title\":\"문의\",\"content\":\"짧음\"}", "ask"), end()));
        assertThat(say("/api/agent", "문의")).doesNotContain("event: approval").contains("문의 내용은 5~2000자");
        gw.scripts.add(List.of(AgentEvent.toolUse(s2, "ask_one_to_one", "{\"title\":\"" + "가".repeat(101) + "\",\"content\":\"사이즈를 바꾸고 싶어요\"}", "ask"), end()));
        assertThat(say("/api/agent", "문의")).doesNotContain("event: approval").contains("문의 제목은 2~100자");
        gw.scripts.add(List.of(AgentEvent.toolUse(s3, "ask_one_to_one", "{\"title\":\"사이즈 교환\",\"content\":\"받은 니트 사이즈를 바꾸고 싶어요\"}", "ask"), waiting()));
        assertThat(say("/api/agent", "문의")).contains("event: approval");
        assertThat(callStatus(s1)).isEqualTo("DENIED");
        assertThat(callStatus(s3)).isEqualTo("ASKED");
    }

    /** 적립금 조정: 권한이 있어도 0원·1천만 원 넘음·없는 회원·탈퇴 회원·사유 없음·금액이 글자면 카드 없이 이유, 맞는 요청만 카드 */
    @Test
    void 적립금_조정은_실행할_수_없는_요청이면_카드를_띄우지_않음() throws Exception {
        session = admin("aicsp", 3);   // CS 담당: 회원 고치기 권한 있음
        String withdrawn = jdbc.queryForList("SELECT l.login_identifier FROM member_login l JOIN member m USING (member_id) WHERE m.member_status_code = 'WITHDRAWN' "
                + "AND l.login_method_code = 'ID' LIMIT 1", String.class).stream().findFirst().orElse(null);
        String[][] cases = {
                {"{\"member_login_id\":\"user01\",\"amount\":0,\"reason\":\"보상\"}", "0원은 안 됨"},
                {"{\"member_login_id\":\"user01\",\"amount\":20000000,\"reason\":\"보상\"}", "1천만 원까지"},
                {"{\"member_login_id\":\"user01\",\"amount\":-20000000,\"reason\":\"보상\"}", "1천만 원까지"},
                {"{\"member_login_id\":\"user01\",\"amount\":99999999999,\"reason\":\"보상\"}", "1천만 원까지"},
                {"{\"member_login_id\":\"user01\",\"amount\":\"천원\",\"reason\":\"보상\"}", "금액을 적어 주세요"},
                {"{\"member_login_id\":\"user01\",\"amount\":10.5,\"reason\":\"보상\"}", "금액을 적어 주세요"},
                {"{\"member_login_id\":\"nosuchmember9\",\"amount\":1000,\"reason\":\"보상\"}", "찾을 수 없습니다"},
                {"{\"member_login_id\":\"user01\",\"amount\":1000,\"reason\":\"  \"}", "사유를 적어 주세요"},
                {"{\"member_login_id\":\"user01\",\"amount\":1000,\"reason\":\"" + "가".repeat(501) + "\"}", "500자"},
                {"{\"amount\":1000,\"reason\":\"보상\"}", "회원 아이디"},
                {"{not json", "읽지 못해"}};
        for (String[] c : cases) {
            String e = id("bad");
            gw.scripts.add(List.of(AgentEvent.toolUse(e, "adjust_points", c[0], "ask"), end()));
            assertThat(say("/api/admin/agent", "조정")).as(c[0]).doesNotContain("event: approval").contains(c[1]);
            assertThat(callStatus(e)).as(c[0]).isEqualTo("DENIED");
        }
        if (withdrawn != null) {
            String e = id("wd");
            gw.scripts.add(List.of(AgentEvent.toolUse(e, "adjust_points", "{\"member_login_id\":\"" + withdrawn + "\",\"amount\":1000,\"reason\":\"보상\"}", "ask"), end()));
            assertThat(say("/api/admin/agent", "조정")).doesNotContain("event: approval").contains("탈퇴 회원");
        }
        String ok = id("ok");
        gw.scripts.add(List.of(AgentEvent.toolUse(ok, "adjust_points", "{\"member_login_id\":\"user01\",\"amount\":-500,\"reason\":\"잘못 준 적립금 회수\"}", "ask"), waiting()));
        assertThat(say("/api/admin/agent", "조정")).contains("event: approval");
        assertThat(callStatus(ok)).isEqualTo("ASKED");
        assertThat(gw.results).isEmpty();   // 아무것도 실행되지 않음
    }
}
