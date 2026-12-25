package com.shoppingmall.agent;

/**
 * Managed Agents 세션에서 온 일 하나를 우리 서버가 쓰기 쉬운 모양으로 줄인 것(에이전트 구현 플랜 1단계).
 * SDK 클래스는 AnthropicAgentGateway 안에만 두고, 나머지 코드는 이것만 봄(시험에서 가짜로 바꿔 끼우기 쉽게).
 *
 * @param kind       종류
 * @param eventId    세션 이벤트 번호(sevt_…). 도구 결과·승인을 보낼 때 이 번호로 답함
 * @param text       MESSAGE: 에이전트가 쓴 글 / ERROR: 오류 설명 / IDLE: 멈춘 까닭(end_turn, requires_action …) / CONFIRMATION: allow·deny
 * @param toolName   TOOL_USE: 부른 도구 이름
 * @param toolInput  TOOL_USE: 도구 입력(JSON 글). 회원번호 같은 신원은 여기서 믿지 않음(플랜: 신원은 서버 세션)
 * @param permission TOOL_USE: allow(바로 실행) · ask(사람 승인 뒤 실행) · deny(실행도 답도 안 함)
 * @param targetId   CONFIRMATION: 이 승인이 가리키는 도구 호출 이벤트 번호
 * @param processed  CONFIRMATION: 서버가 처리했는지(processed_at 있음). 처리 전 승인은 서버가 버릴 수 있어 실행 근거가 못 됨(안내)
 */
public record AgentEvent(Kind kind, String eventId, String text, String toolName, String toolInput, String permission,
                         String targetId, boolean processed) {

    /** 이벤트 종류(글·도구 호출·승인·멈춤·오류·종료·그 밖). */
    public enum Kind { MESSAGE, TOOL_USE, CONFIRMATION, IDLE, ERROR, TERMINATED, OTHER }

    /** 에이전트가 쓴 글 이벤트를 만듦. */
    public static AgentEvent message(String id, String text) { return new AgentEvent(Kind.MESSAGE, id, text, null, null, null, null, true); }

    /** 도구 호출 이벤트를 만듦(도구 이름·입력·권한). */
    public static AgentEvent toolUse(String id, String name, String input, String permission) {
        return new AgentEvent(Kind.TOOL_USE, id, null, name, input, permission, null, true);
    }

    /** 승인 결과 이벤트를 만듦(어느 도구 호출에 대한 허락·거절인지, 서버가 처리했는지). */
    public static AgentEvent confirmation(String id, String toolUseId, boolean allow, boolean processed) {
        return new AgentEvent(Kind.CONFIRMATION, id, allow ? "allow" : "deny", null, null, null, toolUseId, processed);
    }

    /** 멈춤 이벤트를 만듦(멈춘 까닭 포함). */
    public static AgentEvent idle(String id, String why) { return new AgentEvent(Kind.IDLE, id, why, null, null, null, null, true); }

    /** 오류 이벤트를 만듦. */
    public static AgentEvent error(String id, String text) { return new AgentEvent(Kind.ERROR, id, text, null, null, null, null, true); }

    /** 세션 종료 이벤트를 만듦. */
    public static AgentEvent terminated(String id) { return new AgentEvent(Kind.TERMINATED, id, null, null, null, null, null, true); }

    /** 우리가 쓰지 않는 종류의 이벤트를 만듦. */
    public static AgentEvent other() { return new AgentEvent(Kind.OTHER, null, null, null, null, null, null, true); }

    /** 사람 승인이 필요한 도구 호출(ask)이면 true. */
    public boolean needsConfirmation() { return kind == Kind.TOOL_USE && "ask".equals(permission); }

    /** 실행하면 안 되는 도구 호출(deny)이면 true. */
    public boolean denied() { return kind == Kind.TOOL_USE && "deny".equals(permission); }

    /** 멈췄지만 우리 답(도구 결과·승인)을 기다리는 중이면 true */
    public boolean waitingForUs() { return kind == Kind.IDLE && "requires_action".equals(text); }

    /** 이 일로 대화 한 차례가 끝났는지(끝남·종료·우리 답을 기다리지 않는 멈춤) */
    public boolean endsTurn() { return kind == Kind.TERMINATED || (kind == Kind.IDLE && !waitingForUs()); }
}
