package com.shoppingmall.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;


/** 운영 설정 확인(D325). 서버를 통째로 켜지 않고 확인 규칙만 시험 */
class ProdSettingsCheckTest {

    @TempDir java.nio.file.Path dir;   // 사진은 git에 없어 시험용 빈 폴더(shop/img)를 만듦

    /** 운영에 필요한 설정이 모두 바르게 들어간 시험용 환경을 만들어 돌려줌(빈 사진 폴더도 만듦) */
    MockEnvironment ok() {
        try { java.nio.file.Files.createDirectories(dir.resolve("shop/img")); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        return new MockEnvironment().withProperty("admin.allowed-ips", "203.0.113.10").withProperty("admin.two-factor-dev-code", "")
                .withProperty("admin.two-factor-required", "true").withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("server.forward-headers-strategy", "native").withProperty("TOSS_CLIENT_KEY", "ck").withProperty("TOSS_SECRET_KEY", "sk")
                .withProperty("SHOP_STATIC_DIR", dir.toString())
                .withProperty("server.port", "8081").withProperty("management.server.port", "9081").withProperty("management.server.address", "127.0.0.1");
    }

    /** 필수 설정이 다 있으면 문제 목록이 비어 있어야 함 */
    @Test
    void 필수_값이_다_있으면_통과() {
        assertThat(ProdSettingsCheck.problems(ok())).isEmpty();
    }

    /** 필수 값이 비었거나 개발용 값이 남아 있으면 5가지 문제를 모두 알려줘야 함 */
    @Test
    void 비었거나_개발용_값이_남으면_모두_알려줌() {
        List<String> p = ProdSettingsCheck.problems(ok().withProperty("admin.allowed-ips", "").withProperty("admin.two-factor-dev-code", "1234")
                .withProperty("server.servlet.session.cookie.secure", "false").withProperty("TOSS_SECRET_KEY", "").withProperty("SHOP_STATIC_DIR", "no-such-dir"));
        assertThat(p).hasSize(5).anyMatch(s -> s.contains("shop/img")).anyMatch(s -> s.contains("ADMIN_ALLOWED_IPS")).anyMatch(s -> s.contains("ADMIN_TWO_FACTOR_DEV_CODE"))
                .anyMatch(s -> s.contains("secure")).anyMatch(s -> s.contains("TOSS_SECRET_KEY"));
    }

    /** AI 상담을 켰는데 환경 번호·에이전트 번호·API 키가 없으면 알려 주고, 다 넣으면 통과해야 함 */
    @Test
    void AI_상담을_켜면_번호와_키가_있어야_함() {
        List<String> p = ProdSettingsCheck.problems(ok().withProperty("agent.enabled", "true"));
        assertThat(p).hasSize(5).anyMatch(x -> x.contains("AGENT_BUDGET_FALLBACK")).anyMatch(x -> x.contains("AGENT_ENVIRONMENT_ID")).anyMatch(x -> x.contains("ANTHROPIC_API_KEY"));
        assertThat(ProdSettingsCheck.problems(ok().withProperty("agent.enabled", "true").withProperty("agent.environment-id", "env_1")
                .withProperty("agent.customer-agent-id", "agent_1").withProperty("agent.admin-agent-id", "agent_2").withProperty("ANTHROPIC_API_KEY", "k").withProperty("agent.budget.fallback", "off"))).isEmpty();
    }

    /** 연습용(local) AI 상담 모드를 운영에서 켜면 문제로 알려야 함 */
    @Test
    void 연습용_AI_상담은_운영에서_못_씀() {
        assertThat(ProdSettingsCheck.problems(ok().withProperty("agent.enabled", "true").withProperty("agent.mode", "local")))
                .hasSize(1).anyMatch(x -> x.contains("AGENT_MODE=local"));
    }

    /** 운영 지표 주소가 손님 포트와 같거나 바깥(0.0.0.0)에 열리면 문제로 알려야 함 */
    @Test
    void 운영_지표가_손님_포트나_바깥_주소에_열리면_막음() {
        assertThat(ProdSettingsCheck.problems(ok().withProperty("management.server.port", "8081"))).hasSize(1).anyMatch(x -> x.contains("손님 포트"));
        assertThat(ProdSettingsCheck.problems(ok().withProperty("management.server.address", "0.0.0.0"))).hasSize(1).anyMatch(x -> x.contains("127.0.0.1"));
    }

    /** 가짜 결제 승인기(simulated)는 운영에서 쓸 수 없음. 값이 없거나 toss면 통과 */
    @Test
    void 결제_모드는_운영에서_toss만() {
        assertThat(ProdSettingsCheck.problems(ok().withProperty("payment.mode", "simulated"))).hasSize(1).anyMatch(x -> x.contains("PAYMENT_MODE"));
        assertThat(ProdSettingsCheck.problems(ok().withProperty("payment.mode", "toss"))).isEmpty();
    }
}
