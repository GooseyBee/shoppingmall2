package com.shoppingmall.agent;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 에이전트 기능 스위치(에이전트 구현 플랜 1단계). 처음에는 꺼 둠.
 * 켜려면 agent.enabled=true와 환경 번호가 있어야 하고, 키는 개발 PC는 `ant auth login`, 운영은 비밀 저장소의 ANTHROPIC_API_KEY.
 * 에이전트 번호(손님용·관리자용)는 AgentSettings로 다른 곳에서 씀.
 */
@Configuration
public class AgentConfig {

    /** mode: anthropic(진짜 Claude, 요금 듦) · local(서버 안 연습용, 요금 없음 ◆ 2026-12-24) */
    public record AgentSettings(boolean enabled, String customerAgentId, String adminAgentId, String environmentId, String mode) {

        /** mode 없이 만들면 anthropic(진짜 Claude)으로 둠. */
        public AgentSettings(boolean enabled, String customerAgentId, String adminAgentId, String environmentId) {
            this(enabled, customerAgentId, adminAgentId, environmentId, "anthropic");
        }

        /** 연습용(local) 모드면 true. */
        public boolean local() { return "local".equals(mode); }
    }

    /** 설정 파일(agent.*)에서 스위치·에이전트 번호·환경 번호·모드를 읽어 AgentSettings를 만듦. */
    @Bean
    public AgentSettings agentSettings(@Value("${agent.enabled:false}") boolean enabled,
                                       @Value("${agent.customer-agent-id:}") String customerAgentId,
                                       @Value("${agent.admin-agent-id:}") String adminAgentId,
                                       @Value("${agent.environment-id:}") String environmentId,
                                       @Value("${agent.mode:anthropic}") String mode) {
        String m = mode == null ? "" : mode.strip().toLowerCase(java.util.Locale.ROOT);
        // 오타(LOCAL, locla …)가 요금이 드는 진짜 모드로 읽히지 않게, 두 값만 받음(교차 검토 03)
        if (!m.equals("local") && !m.equals("anthropic"))
            throw new IllegalStateException("agent.mode는 local 또는 anthropic만 됩니다: " + mode);
        boolean local = m.equals("local");
        // 연습용은 에이전트 번호가 없어도 되게 이름만 채움(손님용·관리자용을 가르는 데만 씀)
        return new AgentSettings(enabled, local && customerAgentId.isBlank() ? "local_customer" : customerAgentId,
                local && adminAgentId.isBlank() ? "local_admin" : adminAgentId, environmentId, local ? "local" : "anthropic");
    }

    /** AI 요금 한도 설정(달러). 낮출 수만 있고, 코드의 천장($7·하루 $2·대화 $0.15)을 넘지 못함(◆ 2027-01-01) */
    public record BudgetSettings(String file, double totalUsd, double dailyUsd, double sessionUsd, boolean fallbackToLocal) {
        public java.nio.file.Path path() { return java.nio.file.Path.of(file); }
        public long totalMicros() { return Math.round(totalUsd * 1_000_000); }
        public long dailyMicros() { return Math.round(dailyUsd * 1_000_000); }
        public long sessionMicros() { return Math.round(sessionUsd * 1_000_000); }
    }

    /**
     * 장부 파일은 저장소 밖, 사용자 폴더 아래의 정해진 자리(어느 폴더에서 서버를 켜도 같은 장부를 보게. 교차 검토 03).
     * 자리를 바꾸면 누적이 0으로 보이므로 바꾸지 않음.
     */
    @Bean
    public BudgetSettings budgetSettings(@Value("${agent.budget.file:${user.home}/.shoppingmall2/agent-budget.json}") String file,
                                         @Value("${agent.budget.total-usd:7}") double total,
                                         @Value("${agent.budget.daily-usd:2}") double daily,
                                         @Value("${agent.budget.session-usd:0.15}") double session,
                                         @Value("${agent.budget.fallback:local}") String fallback) {
        for (double v : new double[]{total, daily, session})
            if (Double.isNaN(v) || Double.isInfinite(v) || v < 0) throw new IllegalStateException("agent.budget의 금액은 0 이상의 수여야 합니다: " + v);
        if (!fallback.equals("local") && !fallback.equals("off")) throw new IllegalStateException("agent.budget.fallback은 local 또는 off만 됩니다: " + fallback);
        return new BudgetSettings(file, total, daily, session, fallback.equals("local"));
    }

    /** 설정에 맞는 창구(꺼짐·연습용·진짜)를 스프링에 등록함. */
    @Bean
    public AgentGateway agentGateway(AgentSettings s, BudgetSettings b) {
        return gatewayFor(s, b);
    }

    /**
     * 꺼져 있으면 바깥으로 나가지 않는 창구. 켰는데 환경 번호가 없으면 서버를 켤 때 바로 알림.
     * 진짜 창구는 요금 문지기를 거쳐서만 씀. 장부는 진짜 모드일 때만 열고 잠금(연습용 서버·시험이 같은 장부를 잡지 않게).
     */
    static AgentGateway gatewayFor(AgentSettings s, BudgetSettings b) {
        if (!s.enabled()) return new DisabledAgentGateway();
        if (s.local()) return new LocalAgentGateway(s.adminAgentId());   // 바깥으로 아무것도 보내지 않음
        if (s.environmentId() == null || s.environmentId().isBlank())
            throw new IllegalStateException("agent.enabled=true인데 agent.environment-id(AGENT_ENVIRONMENT_ID)가 비어 있습니다");
        if (b == null) throw new IllegalStateException("요금 장부 없이는 진짜 AI를 켜지 않습니다");
        AgentBudget budget = new AgentBudget(b.path(), b.totalMicros(), b.dailyMicros(), b.sessionMicros());
        return new BudgetedAgentGateway(new AnthropicAgentGateway(AnthropicOkHttpClient.fromEnv(), s.environmentId()),
                new LocalAgentGateway(s.adminAgentId()), budget, b.fallbackToLocal());
    }
}
