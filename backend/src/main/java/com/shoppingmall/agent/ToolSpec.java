package com.shoppingmall.agent;

import java.util.List;
import java.util.Map;

/**
 * 에이전트에 알려 주는 custom tool 하나(이름·설명·입력 모양·승인 필요 여부).
 * needsApproval이면 Anthropic 쪽 권한을 always_ask로 두어 사람이 허락해야 실행함(Q181 "바꾸는 일은 승인 뒤").
 * 조회 도구는 always_allow ◆. auto는 손님 글로 허락될 수 있어 쓰지 않음(안내: 바꾸는 도구는 always_ask)
 */
public record ToolSpec(String name, String description, Map<String, Map<String, Object>> properties, List<String> required,
                       boolean needsApproval) {

    /** 글(string) 입력 칸 하나의 모양을 만듦. */
    public static Map<String, Object> text(String description) { return Map.of("type", "string", "description", description); }

    /** 정수(integer) 입력 칸 하나의 모양을 만듦. */
    public static Map<String, Object> integer(String description) { return Map.of("type", "integer", "description", description); }
}
