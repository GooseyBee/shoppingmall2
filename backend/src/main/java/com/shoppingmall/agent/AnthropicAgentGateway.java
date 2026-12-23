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
    public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
        try (var stream = client.beta().sessions().events().streamStreaming(sessionId)) {
            afterOpen.run();
            for (var raw : stream) {
                if (!onEvent.test(toEvent(raw))) return;
            }
        }
    }

    @Override
    public void sendUserMessage(String sessionId, String text) {
        client.beta().sessions().events().send(sessionId, EventSendParams.builder()
                .addEvent(BetaManagedAgentsUserMessageEventParams.builder().addTextContent(text).build())
                .build());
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
            return AgentEvent.message(m.id(), text);
        }
        if (raw.isAgentCustomToolUse()) {
            var t = raw.asAgentCustomToolUse();
            String input;
            try {
                input = ObjectMappers.jsonMapper().writeValueAsString(t.input()._additionalProperties());
            } catch (Exception e) {
                input = "{}";
            }
            // 값이 없으면 비워 둠(allow로 짐작하지 않음). 무엇을 실행할지는 AgentService가 우리 도구 목록으로 다시 정함
            String permission = t.evaluatedPermission().map(p -> p.asString()).orElse(null);
            return AgentEvent.toolUse(t.id(), t.name(), input, permission);
        }
        if (raw.isSessionStatusIdle()) {
            var i = raw.asSessionStatusIdle();
            var r = i.stopReason();
            String why = r.isRequiresAction() ? "requires_action" : r.isEndTurn() ? "end_turn" : r.isRetriesExhausted() ? "retries_exhausted"
                    : r.isBudgetReached() ? "budget_reached" : r.isRefusal() ? "refusal" : "unknown";
            return AgentEvent.idle(i.id(), why);
        }
        if (raw.isSessionError()) {
            var e = raw.asSessionError();
            return AgentEvent.error(e.id(), e.error().toString());
        }
        if (raw.isSessionStatusTerminated()) {
            return AgentEvent.terminated(raw.asSessionStatusTerminated().id());
        }
        if (raw.isUserToolConfirmation()) {
            var c = raw.asUserToolConfirmation();
            boolean allow = c.result().equals(com.anthropic.models.beta.sessions.events.BetaManagedAgentsUserToolConfirmationEvent.Result.ALLOW);
            return AgentEvent.confirmation(c.id(), c.toolUseId(), allow, c.processedAt().isPresent());
        }
        return AgentEvent.other();
    }
}
