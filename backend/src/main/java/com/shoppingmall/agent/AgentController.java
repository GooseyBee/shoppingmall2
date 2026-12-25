package com.shoppingmall.agent;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shoppingmall.common.web.LoginSession;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 손님 AI 상담(에이전트 구현 플랜 2·3단계). ◆ 회원만(비회원 ★2 추천: 로그인한 회원만, 비회원은 주문번호 조회 화면·1:1 문의).
 * 회원번호는 로그인 세션에서만 가져옴.
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentController {

    /** 손님이 보낸 글과 동의 여부. */
    public record Message(String text, Boolean consent) {
    }

    /** 승인 요청에 대한 손님의 답(허락하면 true). */
    public record Decision(Boolean allow) {
    }

    private final AgentService agent;

    /** 로그인한 회원을 AI 대화의 주체(손님 종류)로 만듦. 로그인하지 않았으면 오류. */
    private static AgentService.Actor me(HttpServletRequest req) {
        return new AgentService.Actor(AgentService.Kind.CUSTOMER, LoginSession.requireMemberId(req), null, req);
    }

    /** 손님 AI 상담 상태(켜짐 여부·연습용 여부·로그인 여부·하루 한도·승인 기다리는 호출)를 돌려줌. */
    @GetMapping("/status")
    public Map<String, Object> status(HttpServletRequest req) {
        var m = new LinkedHashMap<String, Object>();
        m.put("enabled", agent.enabled());
        m.put("local", agent.local());
        m.put("loggedIn", LoginSession.memberIdOrNull(req) != null);
        m.put("dailyLimit", AgentService.DAILY_MESSAGE_LIMIT);
        m.put("pending", LoginSession.memberIdOrNull(req) == null ? java.util.List.of() : agent.pending(me(req)));
        return m;
    }

    /** 손님이 쓴 글을 에이전트에 보내고, 답을 화면으로 흘려보냄. */
    @PostMapping("/messages")
    public void message(@RequestBody Message body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        var s = agent.begin(me(req), body.text(), Boolean.TRUE.equals(body.consent()));
        var out = SseOut.open(res);
        out.run(() -> agent.converse(s, body.text(), out));
    }

    /** 승인을 기다리는 도구 호출(주문 취소·1:1 문의 등)에 손님의 허락·거절을 보내고 이어지는 답을 흘려보냄. */
    @PostMapping("/calls/{eventId}")
    public void decide(@PathVariable String eventId, @RequestBody Decision body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean allow = Boolean.TRUE.equals(body.allow());
        var s = agent.decide(me(req), eventId, allow);
        var out = SseOut.open(res);
        out.run(() -> agent.followDecision(s, eventId, allow, out));
    }

    /** 지금 손님의 AI 대화를 끝냄. */
    @PostMapping("/end")
    public Map<String, Object> end(HttpServletRequest req) {
        agent.end(me(req));
        return Map.of("ended", true);
    }
}
