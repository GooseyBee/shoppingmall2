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

    public record AgentSettings(boolean enabled, String customerAgentId, String adminAgentId, String environmentId) {}

    @Bean
    public AgentSettings agentSettings(@Value("${agent.enabled:false}") boolean enabled,
                                       @Value("${agent.customer-agent-id:}") String customerAgentId,
                                       @Value("${agent.admin-agent-id:}") String adminAgentId,
                                       @Value("${agent.environment-id:}") String environmentId) {
        return new AgentSettings(enabled, customerAgentId, adminAgentId, environmentId);
    }

    @Bean
    public AgentGateway agentGateway(AgentSettings s) {
        return gatewayFor(s);
    }

    /** 꺼져 있으면 바깥으로 나가지 않는 창구. 켰는데 환경 번호가 없으면 서버를 켤 때 바로 알림 */
    static AgentGateway gatewayFor(AgentSettings s) {
        if (!s.enabled()) return new DisabledAgentGateway();
        if (s.environmentId() == null || s.environmentId().isBlank())
            throw new IllegalStateException("agent.enabled=true인데 agent.environment-id(AGENT_ENVIRONMENT_ID)가 비어 있습니다");
        return new AnthropicAgentGateway(AnthropicOkHttpClient.fromEnv(), s.environmentId());
    }
}
