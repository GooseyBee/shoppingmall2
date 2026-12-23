package com.shoppingmall.agent;

/**
 * Managed Agents 세션에서 온 일 하나를 우리 서버가 쓰기 쉬운 모양으로 줄인 것(에이전트 구현 플랜 1단계).
 * SDK 클래스는 AnthropicAgentGateway 안에만 두고, 나머지 코드는 이것만 봄(시험에서 가짜로 바꿔 끼우기 쉽게).
 *
 * @param kind       종류
 * @param eventId    세션 이벤트 번호(sevt_…). 도구 결과·승인을 보낼 때 이 번호로 답함
 * @param text       MESSAGE: 에이전트가 쓴 글 / ERROR: 오류 설명 / IDLE: 멈춘 까닭(end_turn, requires_action …)
 * @param toolName   TOOL_USE: 부른 도구 이름
 * @param toolInput  TOOL_USE: 도구 입력(JSON 글). 회원번호 같은 신원은 여기서 믿지 않음(플랜: 신원은 서버 세션)
 * @param permission TOOL_USE: allow(바로 실행) · ask(사람 승인 뒤 실행) · deny(실행도 답도 안 함)
 */
public record AgentEvent(Kind kind, String eventId, String text, String toolName, String toolInput, String permission) {

    public enum Kind { MESSAGE, TOOL_USE, IDLE, ERROR, TERMINATED, OTHER }

    public boolean needsConfirmation() { return kind == Kind.TOOL_USE && "ask".equals(permission); }

    public boolean denied() { return kind == Kind.TOOL_USE && "deny".equals(permission); }

    /** 멈췄지만 우리 답(도구 결과·승인)을 기다리는 중이면 true. 이때는 스트림을 닫지 않음 */
    public boolean waitingForUs() { return kind == Kind.IDLE && "requires_action".equals(text); }
}
