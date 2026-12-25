package com.shoppingmall.agent;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.shoppingmall.common.JobSteps;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * AI 상담 보관 기간이 지난 대화 지우기(에이전트 구현 플랜 5단계). ◆ 마지막으로 쓴 뒤 30일(★3 추천).
 * Anthropic은 세션을 지울 때까지 기록을 보관하므로(안내) 그쪽 세션을 먼저 지우고, 우리 쪽 도구 호출 줄(입력·결과)을 지우고, 세션 줄엔 지운 시각만 남김.
 * 스위치가 꺼져 있으면 Anthropic에 닿을 수 없어 아무것도 하지 않음(켜면 밀린 것을 지움).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentJobs {

    public static final int KEEP_DAYS = 30;

    private final AgentGateway gateway;
    private final JobSteps steps;
    private final JdbcTemplate jdbc;

    /** 매일 새벽 4시 50분에 보관 기간(30일)이 지난 AI 대화 세션을 골라 하나씩 지우고, 지운 개수를 돌려줌. */
    @Scheduled(cron = "0 50 4 * * *", zone = "Asia/Seoul")
    public int purgeOld() {
        LocalDateTime before = LocalDateTime.now().minusDays(KEEP_DAYS);
        List<Long> ids = jdbc.queryForList("SELECT agent_session_id FROM agent_session WHERE agent_session_deleted_at IS NULL "
                + "AND agent_session_last_used_at < ? AND (? OR anthropic_session_identifier LIKE 'ops-%') ORDER BY agent_session_id",
                Long.class, before, !(gateway instanceof DisabledAgentGateway));
        int n = steps.each("AI 상담 보관 기간 지남", ids, id -> purge(id, before));
        if (n > 0) log.info("AI 상담 지움: 세션 {}개", n);
        return n;
    }

    /**
     * 세션 하나를 지움: Anthropic 세션을 지우고(ops- 세션은 건너뜀) 우리 도구 호출 줄을 지운 뒤 지운 시각을 남김.
     * 그사이 다시 썼거나 이미 지웠거나 스위치가 꺼져 있으면 false.
     */
    boolean purge(long id, LocalDateTime before) {
        var row = jdbc.queryForList("SELECT anthropic_session_identifier FROM agent_session WHERE agent_session_id = ? "
                + "AND agent_session_deleted_at IS NULL AND agent_session_last_used_at < ? FOR UPDATE", id, before);
        if (row.isEmpty()) return false;   // 고른 뒤 다시 썼거나 이미 지움
        try {
            String identifier = (String) row.get(0).get("anthropic_session_identifier");
            if (!identifier.startsWith("ops-")) {
                if (gateway instanceof DisabledAgentGateway) return false;
                gateway.deleteSession(identifier);
            }
        } catch (com.anthropic.errors.NotFoundException e) {
            // 이미 없음(콘솔에서 지웠거나 앞선 실행이 지우고 DB만 실패) → 우리 쪽만 정리
        }
        jdbc.update("DELETE FROM agent_tool_call WHERE agent_session_id = ?", id);
        jdbc.update("UPDATE agent_session SET agent_session_deleted_at = NOW(), updated_at = NOW() WHERE agent_session_id = ?", id);
        return true;
    }
}
