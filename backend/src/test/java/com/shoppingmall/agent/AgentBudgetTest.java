package com.shoppingmall.agent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** AI 요금 장부와 문지기: 가짜 사용량을 흘려 한도에서 막히는지, 다시 켜도 누적이 남는지(서버·DB 없이 돎) */
class AgentBudgetTest {

    @TempDir Path dir;
    LocalDate day = LocalDate.of(2027, 1, 1);

    AgentBudget open;

    /** 장부를 (다시) 엶. 앞에 연 것은 닫음 = 서버를 다시 켠 것 */
    AgentBudget budget(long total, long daily, long session) {
        if (open != null) open.close();
        return open = new AgentBudget(dir.resolve("agent-budget.json"), total, daily, session, () -> day);
    }

    @AfterEach
    void close() {
        if (open != null) open.close();
    }

    /** 요금을 마음대로 정하는 가짜 진짜-창구 */
    static class FakeReal implements BudgetedAgentGateway.Metered {
        int opened, followed, n, sent, confirmed, results;
        long capCents;
        Long costAfterTurn = 0L;     // follow가 끝난 뒤 알려 줄 누적 요금. null = 모름
        boolean failCost, stopAtCap, breakStream, resumeNoIdle, stopped = true;
        String idleWhy = "end_turn";
        public String startSession(String agentId, String title) { throw new IllegalStateException("상한 없이 열 수 없음"); }
        public String startSession(String agentId, String title, long capCents) { opened++; this.capCents = capCents; return "sesn_real_" + (++n); }
        public AgentBudget.Reading usage(String id) {
            if (failCost) throw new RuntimeException("끊김");
            Long c = stopAtCap && costAfterTurn != null ? Long.valueOf(Math.min(costAfterTurn, capCents * 10_000)) : costAfterTurn;
            return new AgentBudget.Reading(c, stopped);
        }
        public void follow(String id, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
            followed++;
            afterOpen.run();
            if (breakStream) throw new RuntimeException("스트림 끊김");
            if (resumeNoIdle) { onEvent.test(AgentEvent.idle("e1", "requires_action")); onEvent.test(AgentEvent.message("m1", "이어서 답하는 중")); return; }
            if ("ask".equals(idleWhy)) { onEvent.test(AgentEvent.toolUse("sevt_real_tool", "cancel_order", "{}", "ask")); onEvent.test(AgentEvent.idle("e", "requires_action")); return; }
            onEvent.test(AgentEvent.idle("e", idleWhy));
        }
        public void sendUserMessage(String id, String text) { sent++; }
        public void sendToolResult(String id, String eventId, String result, boolean isError) { results++; }
        public void confirmTool(String id, String eventId, boolean allow) { confirmed++; }
        public void deleteSession(String id) { }
    }

    List<String> turn(AgentGateway g, String id) {
        List<String> said = new ArrayList<>();
        g.follow(id, () -> g.sendUserMessage(id, "안녕하세요"), e -> {
            if (e.kind() == AgentEvent.Kind.MESSAGE) said.add(e.text());
            return !e.endsTurn();
        });
        return said;
    }

    @Test
    void 한도를_코드의_천장보다_높게_줘도_천장에서_멈춤() {
        var s = budget(100_000_000, 100_000_000, 100_000_000).snapshot();
        assertThat(AgentConfig.gatewayFor(new AgentConfig.AgentSettings(true, "a", "b", "", "local"), null)).isInstanceOf(LocalAgentGateway.class);
        assertThat(s.totalLimitMicros()).isEqualTo(7_000_000);
        assertThat(s.dailyLimitMicros()).isEqualTo(2_000_000);
        assertThat(s.sessionLimitMicros()).isEqualTo(150_000);
    }

    @Test
    void 대화_상한은_15센트이고_쓴_돈은_장부에_쌓임() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        assertThat(real.capCents).isEqualTo(15);
        real.costAfterTurn = 25_000L;
        turn(g, id);
        real.costAfterTurn = 60_000L;      // 누적값이므로 더한 것은 35,000
        turn(g, id);
        assertThat(b.snapshot().totalMicros()).isEqualTo(60_000);
        assertThat(real.followed).isEqualTo(2);
    }

    @Test
    void 하루_한도에_닿으면_새_대화는_연습용으로_열리고_다음_날_다시_열림() {
        var b = budget(7_000_000, 320_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        real.costAfterTurn = 150_000L;
        turn(g, g.startSession("agent_customer", "t"));
        turn(g, g.startSession("agent_customer", "t"));
        assertThat(b.snapshot().blocked()).isTrue();
        String third = g.startSession("agent_customer", "t");
        assertThat(third).startsWith("sesn_local_");
        assertThat(real.opened).isEqualTo(2);
        day = day.plusDays(1);
        assertThat(g.startSession("agent_customer", "t")).startsWith("sesn_real_");
    }

    @Test
    void 모두_합쳐_7달러에서_막히고_서버를_다시_켜도_누적이_남음() {
        var real = new FakeReal();
        real.costAfterTurn = 150_000L;
        real.stopAtCap = true;
        long spent = 0;
        for (int d = 0; d < 10 && spent < 7_000_000; d++) {            // 하루 $2씩 여러 날
            var b = budget(7_000_000, 2_000_000, 150_000);             // 날마다 새로 켬(파일에서 다시 읽음)
            var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
            for (int i = 0; i < 50; i++) {
                String id = g.startSession("agent_customer", "t");
                if (id.startsWith("sesn_local_")) break;
                turn(g, id);
            }
            spent = b.snapshot().totalMicros();
            assertThat(spent).isLessThanOrEqualTo(7_000_000);
            day = day.plusDays(1);
        }
        assertThat(spent).isGreaterThan(6_700_000);
        var again = budget(7_000_000, 2_000_000, 150_000);
        assertThat(again.snapshot().totalMicros()).isEqualTo(spent);
        assertThat(again.snapshot().blocked()).isTrue();
        assertThat(new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), again).startSession("agent_customer", "t")).startsWith("sesn_local_");
    }

    @Test
    void 대화_상한에_닿은_대화는_알림을_보이고_연습용으로_이어_감() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.costAfterTurn = 155_000L;          // 상한을 조금 넘겨 끝남(안내: 마지막 요청은 끝까지 감)
        turn(g, id);
        List<String> said = turn(g, id);
        assertThat(real.followed).isEqualTo(1);
        assertThat(said).isNotEmpty();
        assertThat(said.get(0)).isEqualTo(BudgetedAgentGateway.LIMIT_NOTICE);
        assertThat(b.isLocal(id)).isTrue();
        assertThat(b.snapshot().totalMicros()).isEqualTo(155_000);
    }

    @Test
    void 요금을_못_읽으면_잡아_둔_돈을_풀지_않고_나중에_실제_값으로_맞춤() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.failCost = true;
        turn(g, id);
        assertThat(b.snapshot().totalMicros()).isZero();
        assertThat(b.snapshot().heldMicros()).isEqualTo(170_000);       // 상한 15센트 + 마지막 요청 여유 2센트가 한도에 계속 들어감
        real.failCost = false;
        real.costAfterTurn = 30_000L;
        g.startSession("agent_customer", "t");                          // 새 대화를 열기 전에 다시 읽어 맞춤
        assertThat(b.snapshot().totalMicros()).isEqualTo(30_000);
        assertThat(b.snapshot().heldMicros()).isZero();
        assertThat(b.isLocal(id)).isFalse();                            // 한 번 못 읽었다고 연습용으로 굳지 않음
    }

    @Test
    void 운영_설정에서는_한도에_닿으면_연습용으로_넘기지_않고_거절함() {
        var b = budget(170_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b, false);
        String id = g.startSession("agent_customer", "t");
        real.costAfterTurn = 150_000L;
        turn(g, id);
        assertThatThrownBy(() -> g.startSession("agent_customer", "t")).isInstanceOf(com.shoppingmall.common.web.ApiException.class);
        assertThatThrownBy(() -> turn(g, id)).isInstanceOf(com.shoppingmall.common.web.ApiException.class);
        assertThat(real.followed).isEqualTo(1);
        var c = new AgentConfig();
        assertThatThrownBy(() -> c.budgetSettings("x", -1, 2, 0.15, "local")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> c.budgetSettings("x", 7, Double.NaN, 0.15, "local")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> c.budgetSettings("x", 7, 2, 0.15, "lcoal")).isInstanceOf(IllegalStateException.class);
        assertThat(c.budgetSettings("x", 7, 2, 0.15, "off").sessionMicros()).isEqualTo(150_000);
    }

    @Test
    void 동시에_도는_대화가_잡아_둔_돈까지_합쳐_한도를_넘지_않음() {
        var b = budget(450_000, 2_000_000, 150_000);
        b.register("a", "agent_customer", 15);
        b.register("b", "agent_customer", 15);
        b.register("c", "agent_customer", 15);
        assertThat(b.reserve("a")).isTrue();
        assertThat(b.reserve("b")).isTrue();
        assertThat(b.reserve("c")).isFalse();       // 170,000 × 3 > 450,000
        assertThat(b.capCentsForNewSession()).isEqualTo(9);   // 남은 110,000 − 여유 20,000 = 9센트
        assertThatThrownBy(() -> b.reserve("a")).isInstanceOf(IllegalStateException.class);   // 한 대화의 차례는 하나씩
        // 둘 다 상한보다 1센트씩 더 쓰고 끝나도(마지막 요청) 합이 한도 안
        b.settle("a", 160_000L, true);
        b.settle("b", 160_000L, true);
        assertThat(b.snapshot().totalMicros()).isLessThanOrEqualTo(450_000);
    }

    @Test
    void 차례_도중에_서버가_꺼지면_잡아_둔_돈이_남아_다시_쓰이지_않고_켤_때_실제_값으로_맞춤() {
        var b = budget(170_000, 2_000_000, 150_000);
        b.register("a", "agent_customer", 15);
        assertThat(b.reserve("a")).isTrue();
        // settle 없이 꺼짐 → 다시 켬
        var again = budget(170_000, 2_000_000, 150_000);
        assertThat(again.snapshot().heldMicros()).isEqualTo(170_000);
        assertThat(again.capCentsForNewSession()).isZero();
        var real = new FakeReal();
        real.costAfterTurn = 40_000L;
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), again);   // 켤 때 맞춤
        assertThat(again.snapshot().totalMicros()).isEqualTo(40_000);
        assertThat(again.snapshot().heldMicros()).isZero();
        assertThat(g.startSession("agent_customer", "t")).startsWith("sesn_real_");
    }

    @Test
    void 연결이_끊겨_끝나면_아는_만큼만_적고_잡아_둔_돈은_풀지_않음() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.breakStream = true;
        real.costAfterTurn = 10_000L;
        real.stopped = false;                   // 뒤에서 아직 도는 중
        assertThatThrownBy(() -> turn(g, id)).isInstanceOf(RuntimeException.class);
        assertThat(b.snapshot().totalMicros()).isEqualTo(10_000);
        assertThat(b.snapshot().heldMicros()).isEqualTo(160_000);       // 170,000에서 적은 만큼만 뺌
        real.costAfterTurn = 150_000L;          // 그 뒤 돈이 더 나감
        b.reconcile(real::usage);               // 아직 안 멈췄으면 잡아 둔 채
        assertThat(b.snapshot().totalMicros() + b.snapshot().heldMicros()).isGreaterThanOrEqualTo(170_000);
        real.stopped = true;
        b.reconcile(real::usage);
        assertThat(b.snapshot().totalMicros()).isEqualTo(150_000);
        assertThat(b.snapshot().heldMicros()).isZero();
    }

    @Test
    void 멈췄다가_다시_돌기_시작한_채_끝나면_잡아_둔_돈을_풀지_않음() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.resumeNoIdle = true;               // 멈춤 → 다시 글이 옴 → 멈춤 없이 스트림이 끝남
        real.costAfterTurn = 10_000L;
        turn(g, id);
        assertThat(b.snapshot().totalMicros()).isEqualTo(10_000);
        assertThat(b.snapshot().heldMicros()).isEqualTo(160_000);
    }

    @Test
    void 멈춘_것을_봤어도_차례_끝에_읽은_값이_아직_도는_중이면_풀지_않고_나중에_맞춤() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.costAfterTurn = 10_000L;
        real.stopped = false;
        turn(g, id);
        assertThat(b.snapshot().heldMicros()).isEqualTo(160_000);
        real.stopped = true;
        real.costAfterTurn = 30_000L;
        b.reconcile(real::usage);
        assertThat(b.snapshot().totalMicros()).isEqualTo(30_000);
        assertThat(b.snapshot().heldMicros()).isZero();
    }

    @Test
    void 같은_장부를_두_서버가_함께_열_수_없음() {
        budget(7_000_000, 2_000_000, 150_000);
        assertThatThrownBy(() -> new AgentBudget(dir.resolve("agent-budget.json"), 7_000_000, 2_000_000, 150_000))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("다른 서버");
    }

    @Test
    void 자정을_넘겨_끝난_차례는_시작한_날에_적음() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        b.register("a", "agent_customer", 15);
        b.reserve("a");
        day = day.plusDays(1);
        b.settle("a", 100_000L, true);
        assertThat(b.snapshot().todayMicros()).isZero();
        day = day.minusDays(1);
        assertThat(b.snapshot().todayMicros()).isEqualTo(100_000);
    }

    @Test
    void 장부를_거치지_않은_보내기는_막음() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        assertThatThrownBy(() -> g.sendUserMessage(id, "몰래")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> g.confirmTool(id, "sevt_x", true)).isInstanceOf(IllegalStateException.class);
        assertThat(real.sent + real.confirmed).isZero();
    }

    @Test
    void 진짜_쪽에서_승인을_기다리던_일은_한도_뒤에_실행되지_않고_알림만_보임() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.idleWhy = "ask";
        real.costAfterTurn = 150_000L;          // 승인을 기다리며 멈춘 사이 상한에 닿음
        turn(g, id);
        List<AgentEvent> got = new ArrayList<>();
        g.follow(id, () -> g.confirmTool(id, "sevt_real_tool", true), e -> { got.add(e); return !e.endsTurn(); });
        assertThat(real.confirmed).isZero();                                            // 진짜 쪽에 안 감
        assertThat(got).noneMatch(e -> e.kind() == AgentEvent.Kind.CONFIRMATION);       // 실행 근거(승인 처리됨)가 생기지 않음
        assertThat(got).anyMatch(e -> BudgetedAgentGateway.DROPPED_NOTICE.equals(e.text()));
        assertThat(got.get(got.size() - 1).endsTurn()).isTrue();
    }

    @Test
    void Anthropic_세션_한도에_닿은_차례에서_바로_알리고_다음부터_연습용() {
        var b = budget(7_000_000, 2_000_000, 150_000);
        var real = new FakeReal();
        var g = new BudgetedAgentGateway(real, new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_customer", "t");
        real.idleWhy = "budget_reached";
        real.costAfterTurn = 152_000L;
        assertThat(turn(g, id)).containsExactly(BudgetedAgentGateway.LIMIT_NOTICE);
        assertThat(b.isLocal(id)).isTrue();
        assertThat(turn(g, id)).isNotEmpty().doesNotContain(BudgetedAgentGateway.LIMIT_NOTICE);   // 알림은 한 번만
        assertThat(real.followed).isEqualTo(1);
    }

    @Test
    void 처음부터_연습용으로_연_관리자_대화는_서버를_다시_켜도_관리자용() {
        var b = budget(0, 2_000_000, 150_000);
        var g = new BudgetedAgentGateway(new FakeReal(), new LocalAgentGateway("agent_admin"), b);
        String id = g.startSession("agent_admin", "t");
        assertThat(id).startsWith("sesn_local_");
        var again = budget(0, 2_000_000, 150_000);
        assertThat(again.agentIdOf(id)).isEqualTo("agent_admin");
        assertThat(again.isLocal(id)).isTrue();
        assertThat(turn(new BudgetedAgentGateway(new FakeReal(), new LocalAgentGateway("agent_admin"), again), id)).isNotEmpty();
    }

    @Test
    void 쓴_것이_없는_세션은_0원이고_쓴_것이_있으면_반_센트를_더함() throws Exception {
        var m = com.anthropic.core.ObjectMappers.jsonMapper();
        var none = m.readValue("{\"list_cost\":{\"amount\":\"0\",\"currency\":\"USD\"},\"input_tokens\":0,\"output_tokens\":0}", com.anthropic.models.beta.sessions.BetaManagedAgentsSessionUsage.class);
        var tiny = m.readValue("{\"list_cost\":{\"amount\":\"0\",\"currency\":\"USD\"},\"input_tokens\":900,\"output_tokens\":40}", com.anthropic.models.beta.sessions.BetaManagedAgentsSessionUsage.class);
        var some = m.readValue("{\"list_cost\":{\"amount\":\"3\",\"currency\":\"USD\"},\"input_tokens\":90000,\"output_tokens\":4000}", com.anthropic.models.beta.sessions.BetaManagedAgentsSessionUsage.class);
        var unknown = m.readValue("{\"input_tokens\":10}", com.anthropic.models.beta.sessions.BetaManagedAgentsSessionUsage.class);
        assertThat(AnthropicAgentGateway.costMicros(none)).isZero();
        assertThat(AnthropicAgentGateway.costMicros(tiny)).isEqualTo(5_000);
        assertThat(AnthropicAgentGateway.costMicros(some)).isEqualTo(35_000);
        assertThat(AnthropicAgentGateway.costMicros(unknown)).isNull();
    }

    @Test
    void 모드_오타는_진짜_모드가_되지_않고_켤_때_멈춤() {
        var c = new AgentConfig();
        assertThat(c.agentSettings(true, "", "", "", " LOCAL ").local()).isTrue();
        assertThatThrownBy(() -> c.agentSettings(true, "", "", "env_x", "locla")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 장부_파일이_깨져_있으면_빈_장부로_시작하지_않고_멈춤() throws Exception {
        Files.writeString(dir.resolve("agent-budget.json"), "{깨진 글");
        assertThatThrownBy(() -> new AgentBudget(dir.resolve("agent-budget.json"), 7_000_000, 2_000_000, 150_000)).isInstanceOf(IllegalStateException.class);
        Files.writeString(dir.resolve("b.json"), "{}");     // 글로는 맞지만 우리 장부가 아님
        assertThatThrownBy(() -> new AgentBudget(dir.resolve("b.json"), 7_000_000, 2_000_000, 150_000)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 진짜_창구는_상한_없이_세션을_열지_않음() {
        var g = new AnthropicAgentGateway(null, "env_x");
        assertThatThrownBy(() -> g.startSession("agent_a", "t")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> g.startSession("agent_a", "t", 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
