package com.shoppingmall.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.sessions.SessionCreateParams;
import com.anthropic.models.beta.sessions.events.BetaManagedAgentsStreamSessionEvents;
import com.anthropic.models.beta.sessions.events.BetaManagedAgentsUserCustomToolResultEventParams;
import com.anthropic.models.beta.sessions.events.BetaManagedAgentsUserMessageEventParams;
import com.anthropic.models.beta.sessions.events.BetaManagedAgentsUserToolConfirmationEventParams;
import com.anthropic.models.beta.sessions.events.EventSendParams;

import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 진짜 창구: Anthropic Java SDK로 Managed Agents 세션을 다룸(에이전트 구현 플랜 1단계).
 * 쓰는 SDK 함수는 claude-api 안내(java/managed-agents/README.md)와 SDK 3.27.0 클래스에서 확인한 것만 씀.
 * 에이전트·환경은 여기서 만들지 않음(한 번 만들어 번호만 설정에 둠, 플랜 1단계).
 */
public class AnthropicAgentGateway implements AgentGateway {

    private final AnthropicClient client;
    private final String environmentId;

    public AnthropicAgentGateway(AnthropicClient client, String environmentId) {
        this.client = client;
        this.environmentId = environmentId;
    }

    @Override
    public String startSession(String agentId, String title) {
        return client.beta().sessions().create(SessionCreateParams.builder()
                .agent(agentId)
                .environmentId(environmentId)
                .title(title)
                .build()).id();
    }

    @Override
    public void converse(String sessionId, String userText, Predicate<AgentEvent> onEvent) {
        // 스트림을 먼저 열고 보냄: 연 뒤에 생긴 일만 오므로, 보내고 열면 앞부분을 놓치거나 한꺼번에 받음(안내 Stream-first)
        try (var stream = client.beta().sessions().events().streamStreaming(sessionId)) {
            client.beta().sessions().events().send(sessionId, EventSendParams.builder()
                    .addEvent(BetaManagedAgentsUserMessageEventParams.builder().addTextContent(userText).build())
                    .build());
            for (var raw : stream) {
                AgentEvent event = toEvent(raw);
                if (!onEvent.test(event)) return;
                if (event.kind() == AgentEvent.Kind.TERMINATED) return;
                if (event.kind() == AgentEvent.Kind.IDLE && !event.waitingForUs()) return;
            }
        }
    }

    @Override
    public void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError) {
        client.beta().sessions().events().send(sessionId, EventSendParams.builder()
                .addEvent(BetaManagedAgentsUserCustomToolResultEventParams.builder()
                        .customToolUseId(toolUseEventId)
                        .addTextContent(resultText)
                        .isError(isError)
                        .build())
                .build());
    }

    @Override
    public void confirmTool(String sessionId, String toolUseEventId, boolean allow) {
        client.beta().sessions().events().send(sessionId, EventSendParams.builder()
                .addEvent(BetaManagedAgentsUserToolConfirmationEventParams.builder()
                        .toolUseId(toolUseEventId)
                        .result(allow ? BetaManagedAgentsUserToolConfirmationEventParams.Result.ALLOW
                                      : BetaManagedAgentsUserToolConfirmationEventParams.Result.DENY)
                        .build())
                .build());
    }

    @Override
    public void deleteSession(String sessionId) {
        client.beta().sessions().delete(sessionId);
    }

    /** SDK 이벤트를 우리 모양으로. 쓰지 않는 종류는 OTHER */
    static AgentEvent toEvent(BetaManagedAgentsStreamSessionEvents raw) {
        if (raw.isAgentMessage()) {
            var m = raw.asAgentMessage();
            String text = m.content().stream().flatMap(c -> c.text().stream()).map(t -> t.text()).collect(Collectors.joining());
            return new AgentEvent(AgentEvent.Kind.MESSAGE, m.id(), text, null, null, null);
        }
        if (raw.isAgentCustomToolUse()) {
            var t = raw.asAgentCustomToolUse();
            String input;
            try {
                input = ObjectMappers.jsonMapper().writeValueAsString(t.input()._additionalProperties());
            } catch (Exception e) {
                input = "{}";
            }
            String permission = t.evaluatedPermission().map(p -> p.asString()).orElse("allow");
            return new AgentEvent(AgentEvent.Kind.TOOL_USE, t.id(), null, t.name(), input, permission);
        }
        if (raw.isSessionStatusIdle()) {
            var i = raw.asSessionStatusIdle();
            var r = i.stopReason();
            String why = r.isRequiresAction() ? "requires_action" : r.isEndTurn() ? "end_turn" : r.isRetriesExhausted() ? "retries_exhausted"
                    : r.isBudgetReached() ? "budget_reached" : r.isRefusal() ? "refusal" : "unknown";
            return new AgentEvent(AgentEvent.Kind.IDLE, i.id(), why, null, null, null);
        }
        if (raw.isSessionError()) {
            var e = raw.asSessionError();
            return new AgentEvent(AgentEvent.Kind.ERROR, e.id(), e.error().toString(), null, null, null);
        }
        if (raw.isSessionStatusTerminated()) {
            return new AgentEvent(AgentEvent.Kind.TERMINATED, raw.asSessionStatusTerminated().id(), null, null, null, null);
        }
        return new AgentEvent(AgentEvent.Kind.OTHER, null, null, null, null, null);
    }
}
