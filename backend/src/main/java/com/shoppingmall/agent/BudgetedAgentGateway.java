package com.shoppingmall.agent;

import com.shoppingmall.common.web.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 진짜 창구 앞에 서는 문지기(◆ 2027-01-01). 진짜 AI 호출은 모두 여기를 지나고, 요금 장부(AgentBudget)가 허락할 때만 나감.
 * 한도에 닿으면 그 대화는 연습용 창구(LocalAgentGateway, 요금 없음)로 넘겨 이어 감. 넘어간 대화는 다시 진짜로 돌아오지 않음.
 */
public class BudgetedAgentGateway implements AgentGateway {

    /** 요금을 알려 줄 수 있는 진짜 창구 */
    public interface Metered extends AgentGateway {
        /** 대화 상한(센트)을 걸어 세션을 엶 */
        String startSession(String agentId, String title, long capCents);

        /** 이 세션이 지금까지 쓴 돈(micros)과 멈춰 있는지. 쓴 돈을 알 수 없으면 spentMicros = null */
        AgentBudget.Reading usage(String sessionId);
    }

    /** 한도 때문에 연습용으로 이어 갈 때 보이는 알림 */
    public static final String LIMIT_NOTICE = "AI 사용 한도에 닿아, 지금부터는 연습용 도우미(정해진 규칙으로 답함)가 이어서 답합니다.";
    /** 진짜 쪽에서 승인을 기다리던 일이 한도 때문에 실행되지 못했을 때 */
    public static final String DROPPED_NOTICE = "AI 사용 한도에 닿아 방금 승인·거절한 일은 실행되지 않았습니다. 필요하면 다시 요청해 주세요.";

    private final Metered real;
    private final AgentGateway local;
    private final AgentBudget budget;
    private final Map<String, String> localIds = new ConcurrentHashMap<>();          // 우리 대화 번호 → 연습용 창구 안의 대화 번호
    private final Map<String, Set<String>> localToolIds = new ConcurrentHashMap<>(); // 연습용 창구가 낸 도구 호출 번호(이 서버가 켜진 뒤의 것만)
    private final Set<String> noticed = ConcurrentHashMap.newKeySet();               // 한도 알림을 이미 보인 대화
    private final ThreadLocal<Boolean> dropped = ThreadLocal.withInitial(() -> false);

    private final boolean fallbackToLocal;

    public BudgetedAgentGateway(Metered real, AgentGateway local, AgentBudget budget) {
        this(real, local, budget, true);
    }

    /** fallbackToLocal = false(운영): 한도에 닿으면 연습용으로 넘기지 않고 "한도에 닿았습니다"로 거절함 */
    public BudgetedAgentGateway(Metered real, AgentGateway local, AgentBudget budget, boolean fallbackToLocal) {
        this.real = real;
        this.local = local;
        this.budget = budget;
        this.fallbackToLocal = fallbackToLocal;
        budget.reconcile(real::usage);      // 지난번에 못 맞춘 돈을 켤 때 맞춤
    }

    @Override
    public String startSession(String agentId, String title) {
        if (!budget.unsettled().isEmpty()) budget.reconcile(real::usage);
        long cap = budget.capCentsForNewSession();
        if (cap < 1) {
            if (!fallbackToLocal) throw limitReached();
            String id = local.startSession(agentId, title);
            budget.registerLocal(id, agentId);
            localIds.put(id, id);
            return id;
        }
        String id = real.startSession(agentId, title, cap);
        budget.register(id, agentId, cap);
        return id;
    }

    /** 이 대화를 맡을 연습용 대화 번호(없으면 같은 에이전트 종류로 새로 만듦: 서버를 다시 켰거나 진짜에서 넘어온 경우) */
    private String localId(String sessionId) {
        String agentId = budget.agentIdOf(sessionId);
        if (agentId == null) return sessionId;      // 장부에 없는 옛 연습용 대화
        return localIds.computeIfAbsent(sessionId, k -> local.startSession(agentId, "이어 가기"));
    }

    @Override
    public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
        if (!budget.isLocal(sessionId) && budget.reserve(sessionId)) {
            boolean clean = false, hitCap = false;
            boolean[] seen = new boolean[2];    // [0] 멈춤(IDLE·TERMINATED)을 봤는가 [1] 그 까닭이 Anthropic 세션 한도인가
            try {
                real.follow(sessionId, afterOpen, e -> {
                    // 멈춤을 본 뒤에 다른 이벤트가 오면(승인·도구 결과로 다시 돌기 시작) 멈춤 표시를 끔: 마지막에 본 것이 멈춤일 때만 깨끗한 끝
                    seen[0] = e.kind() == AgentEvent.Kind.IDLE || e.kind() == AgentEvent.Kind.TERMINATED;
                    if (e.kind() == AgentEvent.Kind.IDLE && "budget_reached".equals(e.text())) {
                        seen[1] = true;
                        budget.switchToLocal(sessionId);
                        noticed.add(sessionId);
                        onEvent.test(AgentEvent.message("local_limit_notice", LIMIT_NOTICE));   // 끊긴 자리에서 바로 알림
                    }
                    return onEvent.test(e);
                });
                clean = seen[0];
                hitCap = seen[1];
            } finally {
                AgentBudget.Reading r = null;
                try {
                    r = real.usage(sessionId);
                } catch (RuntimeException ignored) {
                    // 못 읽으면 아래에서 보수적으로 적음
                }
                // 멈춘 것을 보고 끝났을 때만 깨끗한 끝. 도중에 끊겼으면 잡아 둔 돈을 풀지 않음
                Long spent = r == null ? null : r.spentMicros();
                // 값을 못 읽었으면 잡아 둔 돈을 풀지 않고 나중에 다시 읽어 맞춤(15센트를 다 쓴 것으로 굳히지 않음)
                // 차례 끝에 읽은 값도 '멈춰 있음'이어야 잡아 둔 돈을 풂. 아직 도는 중이면 그대로 두고 나중에 다시 맞춤(교차 검토 2027-01-02)
                budget.settle(sessionId, spent, clean && spent != null && r.stopped());
                if (hitCap) budget.switchToLocal(sessionId);
            }
            return;
        }
        if (!fallbackToLocal && budget.wasReal(sessionId)) throw limitReached();
        // 연습용으로 이어 감
        if (noticed.add(sessionId) && !onEvent.test(AgentEvent.message("local_limit_notice", LIMIT_NOTICE))) return;
        String lid = localId(sessionId);
        dropped.set(false);
        try {
            local.follow(lid, afterOpen, e -> {
                if (e.kind() == AgentEvent.Kind.TOOL_USE && e.eventId() != null)
                    localToolIds.computeIfAbsent(sessionId, k -> ConcurrentHashMap.newKeySet()).add(e.eventId());
                return onEvent.test(e);
            });
            if (dropped.get()) {
                // 진짜 쪽에서 기다리던 승인·결과는 보내지 않았음 → 그 일은 실행되지 않음. 화면이 멈춰 있지 않게 알리고 차례를 끝냄
                onEvent.test(AgentEvent.message("local_dropped_notice", DROPPED_NOTICE));
                onEvent.test(AgentEvent.idle("local_dropped_idle", "end_turn"));
            }
        } finally {
            dropped.remove();
        }
    }

    private static ApiException limitReached() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AGENT_BUDGET_LIMIT", "AI 상담 사용 한도에 닿았습니다. 1:1 문의를 이용해 주세요");
    }

    /** 진짜 쪽으로 보내도 되는지: 연습용으로 넘어가지 않았고, 이 대화의 차례가 장부에 잡혀 도는 중이어야 함 */
    private boolean toReal(String sessionId) {
        if (budget.isLocal(sessionId)) return false;
        if (!budget.isActive(sessionId))
            throw new IllegalStateException("요금 장부에 잡히지 않은 진짜 AI 호출입니다(follow 안에서만 보냅니다): " + sessionId);
        return true;
    }

    /** 연습용 창구가 낸 도구 호출인지. 아니면(진짜 쪽에서 기다리던 것, 서버를 다시 켜기 전의 것) 연습용에 넘기지 않음 */
    private boolean knownToLocal(String sessionId, String toolUseEventId) {
        Set<String> ids = localToolIds.get(sessionId);
        if (ids != null && ids.contains(toolUseEventId)) return true;
        dropped.set(true);
        return false;
    }

    @Override
    public void sendUserMessage(String sessionId, String text) {
        if (toReal(sessionId)) real.sendUserMessage(sessionId, text);
        else local.sendUserMessage(localId(sessionId), text);
    }

    @Override
    public void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError) {
        if (toReal(sessionId)) real.sendToolResult(sessionId, toolUseEventId, resultText, isError);
        else if (knownToLocal(sessionId, toolUseEventId)) local.sendToolResult(localId(sessionId), toolUseEventId, resultText, isError);
    }

    @Override
    public void confirmTool(String sessionId, String toolUseEventId, boolean allow) {
        if (toReal(sessionId)) real.confirmTool(sessionId, toolUseEventId, allow);
        else if (knownToLocal(sessionId, toolUseEventId)) local.confirmTool(localId(sessionId), toolUseEventId, allow);
    }

    /** 지우기는 요금이 들지 않음. 진짜로 열었던 대화는 진짜 쪽에서도 지움 */
    @Override
    public void deleteSession(String sessionId) {
        // 장부에 없더라도 연습용 번호가 아니면 진짜 쪽 세션으로 보고 지움(장부가 생기기 전에 연 세션)
        if (budget.wasReal(sessionId) || (budget.agentIdOf(sessionId) == null && !sessionId.startsWith("sesn_local_"))) real.deleteSession(sessionId);
        String l = localIds.remove(sessionId);
        localToolIds.remove(sessionId);
        noticed.remove(sessionId);
        if (l != null) local.deleteSession(l);
        else if (!budget.wasReal(sessionId)) local.deleteSession(sessionId);
    }
}
