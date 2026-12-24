package com.shoppingmall.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 연습용 에이전트(agent.mode=local) 시험. 바깥으로 아무것도 보내지 않음(요금 없음).
 * 진짜 창구 자리에 LocalAgentGateway를 그대로 끼워 화면 API → 도구 → 승인 → 정리 글까지 한 번에 지나 봄.
 */
@SpringBootTest(properties = {"agent.enabled=true", "agent.mode=local"})
@AutoConfigureMockMvc
@Transactional
class LocalAgentFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AgentGateway gateway;

    MockHttpSession session = new MockHttpSession();

    void login() throws Exception {
        var r = mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"user01\",\"password\":\"Test12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) session = now;
    }

    String say(String text) throws Exception {
        return mvc.perform(post("/api/agent/messages").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\",\"consent\":true}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void 연습용으로_켜면_바깥_창구가_아님() throws Exception {
        assertThat(gateway).isInstanceOf(LocalAgentGateway.class);
        login();
        mvc.perform(get("/api/agent/status").session(session)).andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.local").value(true));
    }

    @Test
    void 조회는_바로_답하고_바꾸는_일은_승인_카드에서_멈추고_거절하면_안_함() throws Exception {
        login();
        String out = say("적립금 얼마야");
        assertThat(out).contains("event: tool").contains("\"DONE\"").contains("적립금 잔액은").contains("event: done");

        String policy = say("반품 기준 알려줘");
        assertThat(policy).contains("기본 배송비").contains("단순변심 반품");

        long me = jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user01'", Long.class);
        String mine = jdbc.queryForObject("SELECT order_number FROM orders WHERE member_id = ? ORDER BY order_id DESC LIMIT 1", String.class, me);
        String ask = say("주문 " + mine + " 취소해줘");
        assertThat(ask).contains("event: approval").contains("cancel_unpaid_order").contains("event: waiting");
        String eventId = jdbc.queryForObject("SELECT anthropic_event_identifier FROM agent_tool_call WHERE agent_tool_name = 'cancel_unpaid_order' AND agent_tool_call_status_code = 'ASKED' "
                + "ORDER BY agent_tool_call_id DESC LIMIT 1", String.class);

        String no = mvc.perform(post("/api/agent/calls/" + eventId).session(session).contentType(MediaType.APPLICATION_JSON).content("{\"allow\":false}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(no).contains("진행하지 않았습니다");
        assertThat(jdbc.queryForObject("SELECT agent_tool_call_status_code FROM agent_tool_call WHERE anthropic_event_identifier = ?", String.class, eventId)).isEqualTo("REJECTED");
    }

    @Test
    void 모르는_말은_도구를_부르지_않고_예시를_알려_줌() {
        var g = new LocalAgentGateway("local_admin");
        assertThat(g.customerPlan("안녕")).isNull();
        assertThat(g.customerPlan("검정 코트 찾아줘").input().get("keyword").asString()).isEqualTo("코트");
        assertThat(g.customerPlan("20261125-7K3F9Q 어디쯤이야").tool()).isEqualTo("order_status");
        assertThat(g.customerPlan("20261125-7K3F9Q 취소해줘").tool()).isEqualTo("cancel_unpaid_order");
        assertThat(g.adminPlan("user05 적립금 1,000원 더해줘").input().get("amount").asInt()).isEqualTo(1000);
        assertThat(g.adminPlan("오늘 할 일").tool()).isEqualTo("work_summary");
        assertThat(g.adminPlan("재고 부족").tool()).isEqualTo("stock_alerts");
    }
}
