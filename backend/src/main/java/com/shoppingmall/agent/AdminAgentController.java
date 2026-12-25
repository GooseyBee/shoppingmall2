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

import com.shoppingmall.admin.service.AdminAuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 AI 도우미(에이전트 구현 플랜 4단계). 로그인한 관리자면 누구나 대화할 수 있고, 도구마다 AdminGate가 권한을 확인하고 접속기록을 남김.
 * 대화가 몇 분 걸릴 수 있어 @AdminApi(한 트랜잭션)로 감싸지 않음: AdminWebConfig에서 이 컨트롤러만 뺌(허용 IP·보안 머리글은 그대로) ◆
 */
@RestController
@RequestMapping("/api/admin/agent")
@RequiredArgsConstructor
public class AdminAgentController {

    private final AgentService agent;
    private final RecoverySimulation recovery;
    private final AdminAuthService auth;

    private AgentService.Actor me(HttpServletRequest req) {
        return new AgentService.Actor(AgentService.Kind.ADMIN, null, auth.require(req).adminId(), req);
    }

    @GetMapping("/status")
    public Map<String, Object> status(HttpServletRequest req) {
        var a = me(req);
        var m = new LinkedHashMap<String, Object>();
        m.put("enabled", agent.enabled());
        m.put("local", agent.local());
        m.put("dailyLimit", AgentService.DAILY_MESSAGE_LIMIT);
        m.put("pending", agent.pending(a));
        return m;
    }

    @PostMapping("/messages")
    public void message(@RequestBody AgentController.Message body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        var s = agent.begin(me(req), body.text(), Boolean.TRUE.equals(body.consent()));
        var out = SseOut.open(res);
        out.run(() -> agent.converse(s, body.text(), out));
    }

    @PostMapping("/calls/{eventId}")
    public void decide(@PathVariable String eventId, @RequestBody AgentController.Decision body, HttpServletRequest req, HttpServletResponse res) throws IOException {
        boolean allow = Boolean.TRUE.equals(body.allow());
        if (eventId.startsWith("ops-")) {
            Object result = recovery.decide(req, eventId, allow);
            SseOut.open(res).send("done", result);
            return;
        }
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
