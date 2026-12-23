package com.shoppingmall.agent;

import java.util.function.Predicate;

/** 기능 스위치(agent.enabled)가 꺼져 있을 때의 창구. 어떤 호출도 바깥으로 나가지 않고 바로 거절함 */
public class DisabledAgentGateway implements AgentGateway {

    public static final String MESSAGE = "AI 상담이 꺼져 있습니다(agent.enabled=false)";

    private static IllegalStateException off() { return new IllegalStateException(MESSAGE); }

    @Override public String startSession(String agentId, String title) { throw off(); }
    @Override public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) { throw off(); }
    @Override public void sendUserMessage(String sessionId, String text) { throw off(); }
    @Override public void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError) { throw off(); }
    @Override public void confirmTool(String sessionId, String toolUseEventId, boolean allow) { throw off(); }
    @Override public void deleteSession(String sessionId) { throw off(); }
}
