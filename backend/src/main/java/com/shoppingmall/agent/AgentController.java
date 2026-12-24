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

    public record Message(String text, Boolean consent) {
    }

    public record Decision(Boolean allow) {
    }

    private final AgentService agent;

    private static AgentService.Actor me(HttpServletRequest req) {
        return new AgentService.Actor(AgentService.Kind.CUSTOMER, LoginSession.requireMemberId(req), null, req);
    }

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

    @PostMapping("/messages")
    public void message(@RequestBody Message body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        var s = agent.begin(me(req), body.text(), Boolean.TRUE.equals(body.consent()));
        var out = SseOut.open(res);
        out.run(() -> agent.converse(s, body.text(), out));
    }

    @PostMapping("/calls/{eventId}")
    public void decide(@PathVariable String eventId, @RequestBody Decision body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean allow = Boolean.TRUE.equals(body.allow());
        var s = agent.decide(me(req), eventId, allow);
        var out = SseOut.open(res);
        out.run(() -> agent.followDecision(s, eventId, allow, out));
    }

    @PostMapping("/end")
    public Map<String, Object> end(HttpServletRequest req) {
        agent.end(me(req));
        return Map.of("ended", true);
    }
}
