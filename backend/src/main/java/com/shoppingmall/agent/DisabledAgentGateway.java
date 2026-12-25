package com.shoppingmall.agent;

import java.util.function.Predicate;

/** 기능 스위치(agent.enabled)가 꺼져 있을 때의 창구. 어떤 호출도 바깥으로 나가지 않고 바로 거절함 */
public class DisabledAgentGateway implements AgentGateway {

    public static final String MESSAGE = "AI 상담이 꺼져 있습니다(agent.enabled=false)";

    /** 꺼져 있다는 오류를 만듦. 아래 모든 메서드가 이것을 던짐. */
    private static IllegalStateException off() { return new IllegalStateException(MESSAGE); }

    /** 세션 만들기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public String startSession(String agentId, String title) { throw off(); }
    /** 스트림 따라가기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) { throw off(); }
    /** 글 보내기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public void sendUserMessage(String sessionId, String text) { throw off(); }
    /** 도구 결과 보내기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError) { throw off(); }
    /** 승인 답 보내기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public void confirmTool(String sessionId, String toolUseEventId, boolean allow) { throw off(); }
    /** 세션 지우기: 꺼져 있으므로 바로 오류를 냄 */
    @Override public void deleteSession(String sessionId) { throw off(); }
}
