package com.shoppingmall.agent;

import java.util.function.Predicate;

/**
 * Claude Managed Agents와 주고받는 창구(에이전트 구현 플랜 1단계).
 * 진짜는 AnthropicAgentGateway, 스위치가 꺼져 있으면 DisabledAgentGateway, 시험에서는 가짜를 씀.
 */
public interface AgentGateway {

    /** 에이전트(agentId)로 새 대화 세션을 만들고 세션 번호(sesn_…)를 돌려줌 */
    String startSession(String agentId, String title);

    /**
     * 스트림을 먼저 연 뒤 손님 말을 보내고, 오는 일을 하나씩 onEvent에 넘김.
     * onEvent가 false를 돌려주거나, 세션이 끝나거나, 우리 답을 기다리지 않는 상태로 멈추면 돌아옴.
     */
    void converse(String sessionId, String userText, Predicate<AgentEvent> onEvent);

    /** custom tool을 우리 서버에서 실행한 결과를 돌려줌. toolUseEventId = TOOL_USE 이벤트의 번호 */
    void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError);

    /** ask로 멈춘 도구 호출에 사람이 고른 답(허락·거절)을 보냄 */
    void confirmTool(String sessionId, String toolUseEventId, boolean allow);

    /** 세션과 그 기록을 Anthropic에서 지움(보관 기간이 지났을 때, 플랜 5단계) */
    void deleteSession(String sessionId);
}
