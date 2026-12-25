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
        boolean local = "local".equals(mode);
        // 연습용은 에이전트 번호가 없어도 되게 이름만 채움(손님용·관리자용을 가르는 데만 씀)
        return new AgentSettings(enabled, local && customerAgentId.isBlank() ? "local_customer" : customerAgentId,
                local && adminAgentId.isBlank() ? "local_admin" : adminAgentId, environmentId, local ? "local" : "anthropic");
    }

    /** 설정에 맞는 창구(꺼짐·연습용·진짜)를 스프링에 등록함. */
    @Bean
    public AgentGateway agentGateway(AgentSettings s) {
        return gatewayFor(s);
    }

    /** 꺼져 있으면 바깥으로 나가지 않는 창구. 켰는데 환경 번호가 없으면 서버를 켤 때 바로 알림 */
    static AgentGateway gatewayFor(AgentSettings s) {
        if (!s.enabled()) return new DisabledAgentGateway();
        if (s.local()) return new LocalAgentGateway(s.adminAgentId());   // 바깥으로 아무것도 보내지 않음
        if (s.environmentId() == null || s.environmentId().isBlank())
            throw new IllegalStateException("agent.enabled=true인데 agent.environment-id(AGENT_ENVIRONMENT_ID)가 비어 있습니다");
        return new AnthropicAgentGateway(AnthropicOkHttpClient.fromEnv(), s.environmentId());
    }
}
