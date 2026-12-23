package com.shoppingmall.agent;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.sessions.events.BetaManagedAgentsStreamSessionEvents;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 에이전트 구현 플랜 1단계: 기능 스위치와 이벤트 바꾸기. 바깥(Anthropic)으로는 아무것도 보내지 않음 */
class AgentGatewayTest {

    @Test
    void 스위치가_꺼져_있으면_바깥으로_나가지_않고_바로_거절() {
        AgentGateway g = AgentConfig.gatewayFor(new AgentConfig.AgentSettings(false, "", "", ""));
        assertThat(g).isInstanceOf(DisabledAgentGateway.class);
        assertThatThrownBy(() -> g.startSession("agent_x", "t")).hasMessageContaining("꺼져");
        assertThatThrownBy(() -> g.follow("sesn_x", () -> { }, e -> true)).hasMessageContaining("꺼져");
        assertThatThrownBy(() -> g.confirmTool("sesn_x", "sevt_x", true)).hasMessageContaining("꺼져");
    }

    @Test
    void 켰는데_환경_번호가_없으면_서버를_켤_때_알림() {
        assertThatThrownBy(() -> AgentConfig.gatewayFor(new AgentConfig.AgentSettings(true, "agent_a", "agent_b", " ")))
                .hasMessageContaining("agent.environment-id");
    }

    private static AgentEvent parse(String json) throws Exception {
        return AnthropicAgentGateway.toEvent(ObjectMappers.jsonMapper().readValue(json, BetaManagedAgentsStreamSessionEvents.class));
    }

    @Test
    void 도구_호출_이벤트는_이름_입력_권한을_꺼냄() throws Exception {
        AgentEvent e = parse("""
            {"type":"agent.custom_tool_use","id":"sevt_1","name":"my_orders","input":{"member_id":999},
             "evaluated_permission":"ask","processed_at":"2026-12-23T00:00:00Z"}""");
        assertThat(e.kind()).isEqualTo(AgentEvent.Kind.TOOL_USE);
        assertThat(e.eventId()).isEqualTo("sevt_1");
        assertThat(e.toolName()).isEqualTo("my_orders");
        assertThat(e.toolInput()).contains("\"member_id\":999");
        assertThat(e.needsConfirmation()).isTrue();
        assertThat(e.denied()).isFalse();
    }

    @Test
    void 거절된_도구_호출은_denied() throws Exception {
        AgentEvent e = parse("""
            {"type":"agent.custom_tool_use","id":"sevt_2","name":"cancel_order","input":{},
             "evaluated_permission":"deny","processed_at":"2026-12-23T00:00:00Z"}""");
        assertThat(e.denied()).isTrue();
        assertThat(e.needsConfirmation()).isFalse();
    }

    @Test
    void 글과_멈춤_이벤트() throws Exception {
        AgentEvent m = parse("""
            {"type":"agent.message","id":"sevt_3","content":[{"type":"text","text":"주문은 "},{"type":"text","text":"배송 중입니다."}],
             "processed_at":"2026-12-23T00:00:00Z"}""");
        assertThat(m.kind()).isEqualTo(AgentEvent.Kind.MESSAGE);
        assertThat(m.text()).isEqualTo("주문은 배송 중입니다.");

        AgentEvent waiting = parse("""
            {"type":"session.status_idle","id":"sevt_4","stop_reason":{"type":"requires_action","event_ids":["sevt_1"]},
             "processed_at":"2026-12-23T00:00:00Z"}""");
        assertThat(waiting.waitingForUs()).isTrue();

        AgentEvent done = parse("""
            {"type":"session.status_idle","id":"sevt_5","stop_reason":{"type":"end_turn"},"processed_at":"2026-12-23T00:00:00Z"}""");
        assertThat(done.kind()).isEqualTo(AgentEvent.Kind.IDLE);
        assertThat(done.waitingForUs()).isFalse();
        assertThat(done.text()).isEqualTo("end_turn");
    }

    @Test
    void 승인_메아리는_처리됐는지와_가리키는_호출을_읽음() throws Exception {
        String json = """
                {"type":"user.tool_confirmation","id":"sevt_c1","tool_use_id":"sevt_t1","result":"allow","processed_at":"2026-12-24T01:00:00Z"}
                """;
        var e = AnthropicAgentGateway.toEvent(com.anthropic.core.ObjectMappers.jsonMapper().readValue(json,
                com.anthropic.models.beta.sessions.events.BetaManagedAgentsStreamSessionEvents.class));
        org.assertj.core.api.Assertions.assertThat(e.kind()).isEqualTo(AgentEvent.Kind.CONFIRMATION);
        org.assertj.core.api.Assertions.assertThat(e.targetId()).isEqualTo("sevt_t1");
        org.assertj.core.api.Assertions.assertThat(e.text()).isEqualTo("allow");
        org.assertj.core.api.Assertions.assertThat(e.processed()).isTrue();
        org.assertj.core.api.Assertions.assertThat(e.endsTurn()).isFalse();
    }
}
