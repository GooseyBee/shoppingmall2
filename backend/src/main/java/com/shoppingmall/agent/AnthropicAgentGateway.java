package com.shoppingmall.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.BetaCurrency;
import com.anthropic.models.beta.BetaMonetaryAmount;
import com.anthropic.models.beta.sessions.BetaManagedAgentsSession;
import com.anthropic.models.beta.sessions.BetaManagedAgentsSessionUsage;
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
public class AnthropicAgentGateway implements BudgetedAgentGateway.Metered {

    private final AnthropicClient client;
    private final String environmentId;

    /** Anthropic 접속 도구와 쓸 환경 번호를 받아 둠. */
    public AnthropicAgentGateway(AnthropicClient client, String environmentId) {
        this.client = client;
        this.environmentId = environmentId;
    }

    /** 상한 없이는 세션을 열지 않음(요금 장부를 거치지 않는 길을 막음 ◆ 2027-01-01). */
    @Override
    public String startSession(String agentId, String title) {
        throw new IllegalStateException("진짜 AI 세션은 상한을 걸어서만 엽니다(BudgetedAgentGateway를 거쳐야 함)");
    }

    /**
     * 에이전트 번호로 새 세션을 만들고 세션 번호를 돌려줌. Anthropic의 세션 한도(budget)를 함께 걸어,
     * 우리 장부가 틀려도 이 세션은 상한(센트)에서 멈춤(안내 shared/managed-agents-core.md "Session budgets": 금액은 센트 정수 글자, USD만).
     */
    @Override
    public String startSession(String agentId, String title, long capCents) {
        if (capCents < 1) throw new IllegalArgumentException("세션 상한은 1센트 이상이어야 합니다");
        return client.beta().sessions().create(SessionCreateParams.builder()
                .agent(agentId)
                .environmentId(environmentId)
                .title(title)
                .limitBudget(BetaMonetaryAmount.builder().amount(Long.toString(capCents)).currency(BetaCurrency.USD).build())
                .build()).id();
    }

    /**
     * 이 세션이 지금까지 쓴 돈(정가 기준 list_cost: 모델 토큰 + 실행 시간)과 멈춰 있는지.
     * list_cost는 센트로 반올림돼 오므로(안내: 위아래 반 센트까지 다를 수 있음) 쓴 것이 있으면 반 센트를 더해 모자라지 않게 셈.
     * 토큰도 0이고 금액도 0이면 0. 금액이 오지 않으면 null(부른 쪽이 보수적으로 적음).
     */
    @Override
    public AgentBudget.Reading usage(String sessionId) {
        var session = client.beta().sessions().retrieve(sessionId);
        var status = session.status();
        boolean stopped = status.equals(BetaManagedAgentsSession.Status.IDLE) || status.equals(BetaManagedAgentsSession.Status.TERMINATED);
        return new AgentBudget.Reading(costMicros(session.usage()), stopped);
    }

    /** 사용량에서 쓴 돈을 뽑음(시험하기 쉽게 따로 둠) */
    static Long costMicros(BetaManagedAgentsSessionUsage usage) {
        boolean used = usage.inputTokens().orElse(0L) + usage.outputTokens().orElse(0L) + usage.cacheReadInputTokens().orElse(0L) > 0
                || usage.activeSeconds().orElse(0.0) > 0;
        return usage.listCost().map(c -> {
            long cents = Long.parseLong(c.amount());
            return cents * 10_000L + (cents > 0 || used ? 5_000L : 0L);
        }).orElse(null);
    }

    /** 세션 이벤트 스트림을 먼저 연 뒤 afterOpen을 하고, 오는 이벤트를 우리 모양으로 바꿔 onEvent에 넘김(false면 멈춤). */
    @Override
    public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
        try (var stream = client.beta().sessions().events().streamStreaming(sessionId)) {
            afterOpen.run();
            for (var raw : stream) {
                if (!onEvent.test(toEvent(raw))) return;
            }
        }
    }

    /** 손님·관리자가 쓴 글을 세션에 보냄. */
    @Override
    public void sendUserMessage(String sessionId, String text) {
        client.beta().sessions().events().send(sessionId, EventSendParams.builder()
                .addEvent(BetaManagedAgentsUserMessageEventParams.builder().addTextContent(text).build())
                .build());
    }

    /** 우리 서버에서 실행한 도구 결과(오류 여부 포함)를 세션에 보냄. */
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

    /** 승인을 기다리는 도구 호출에 허락·거절을 보냄. */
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

    /** Anthropic에서 세션과 그 기록을 지움. */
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
