package com.shoppingmall.payment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.shoppingmall.payment.gateway.PaymentGateway;
import com.shoppingmall.payment.gateway.SimulatedPaymentGateway;
import com.shoppingmall.payment.gateway.TossPaymentsGateway;

/** 개발 전용 가짜 결제 승인기: 언제 만들어지는지(운영에서는 안 됨)와 승인·취소 규칙 */
class SimulatedPaymentGatewayTest {

    final ApplicationContextRunner ctx = new ApplicationContextRunner().withUserConfiguration(SimulatedPaymentGateway.class, TossPaymentsGateway.class);

    @Test
    void 기본_설정에서는_토스만_만들어짐() {
        ctx.run(c -> assertThat(c.getBean(PaymentGateway.class)).isInstanceOf(TossPaymentsGateway.class));
        ctx.withPropertyValues("payment.mode=toss").run(c -> assertThat(c.getBean(PaymentGateway.class)).isInstanceOf(TossPaymentsGateway.class));
    }

    @Test
    void DB가_이_PC가_아니거나_프로필에_prod가_들어가면_켜지지_않음() {
        String local = "jdbc:mysql://localhost:3307/shoppingmall?x=1";
        assertThat(SimulatedPaymentGateway.notAllowed(local, new String[0])).isNull();
        assertThat(SimulatedPaymentGateway.notAllowed("jdbc:mysql://127.0.0.1:3306/a", new String[]{"dev"})).isNull();
        assertThat(SimulatedPaymentGateway.notAllowed("jdbc:mysql://db.internal:3306/shop", new String[0])).contains("db.internal");
        assertThat(SimulatedPaymentGateway.notAllowed("jdbc:mysql://localhost.evil.com:3306/shop", new String[0])).isNotNull();
        assertThat(SimulatedPaymentGateway.notAllowed("", new String[0])).isNotNull();
        assertThat(SimulatedPaymentGateway.notAllowed(local, new String[]{"production"})).contains("production");
        assertThat(SimulatedPaymentGateway.notAllowed(local, new String[]{"dev", "PROD-kr"})).isNotNull();
        // 프로필 없이 운영 DB 주소로 켜면 서버가 켜지지 않음
        ctx.withPropertyValues("payment.mode=simulated", "spring.datasource.url=jdbc:mysql://10.0.0.5:3306/shop").run(c -> assertThat(c).hasFailed());
        ctx.withPropertyValues("payment.mode=simulated", "spring.profiles.active=production", "spring.datasource.url=" + local).run(c -> assertThat(c).hasFailed());
        ctx.withPropertyValues("payment.mode=SIMULATED", "spring.datasource.url=" + local).run(c -> assertThat(c.getBeansOfType(PaymentGateway.class)).hasSize(1));
    }

    @Test
    void simulated로_켜면_가짜만_만들어짐() {
        ctx.withPropertyValues("payment.mode=simulated", "spring.datasource.url=jdbc:mysql://localhost:3307/shoppingmall").run(c -> assertThat(c.getBean(PaymentGateway.class)).isInstanceOf(SimulatedPaymentGateway.class));
    }

    @Test
    void 운영에서는_simulated로_적어도_가짜가_만들어지지_않음() {
        ctx.withPropertyValues("payment.mode=simulated", "spring.profiles.active=prod").run(c -> {
            assertThat(c.getBeansOfType(SimulatedPaymentGateway.class)).isEmpty();
            assertThat(c.getBeansOfType(PaymentGateway.class)).isEmpty();   // 결제 창구가 없어 서버가 켜지지 않음
        });
    }

    @Test
    void 키의_머리말대로_승인하거나_거절함() {
        var g = new SimulatedPaymentGateway();
        var card = g.confirm("sim_card_1", "req-1", 50_000);
        assertThat(card.ok()).isTrue();
        assertThat(card.responseText()).contains("\"status\":\"DONE\"").contains("\"method\":\"카드\"").contains("\"totalAmount\":50000");
        assertThat(g.confirm("sim_easy_1", "req-2", 1_000).responseText()).contains("간편결제");
        assertThat(g.confirm("sim_fail_1", "req-3", 1_000).httpStatus()).isEqualTo(400);
        assertThat(g.confirm("tviva2027", "req-4", 1_000).httpStatus()).isEqualTo(404);   // 진짜 토스 키 모양은 받지 않음
        assertThat(g.lookup("sim_fail_1").httpStatus()).isEqualTo(404);
        // 같은 키를 다른 금액으로 다시 승인할 수 없음
        assertThat(g.confirm("sim_card_1", "req-1", 50_000).ok()).isTrue();
        assertThat(g.confirm("sim_card_1", "req-1", 1).ok()).isFalse();
    }

    @Test
    void 취소는_남은_금액_안에서만_되고_같은_멱등키는_한_번만_뺌() {
        var g = new SimulatedPaymentGateway();
        g.confirm("sim_card_2", "req-1", 30_000);
        assertThat(g.cancel("sim_card_2", "변심", 10_000, "k1", null).responseText()).contains("PARTIAL_CANCELED").contains("\"balanceAmount\":20000");
        assertThat(g.cancel("sim_card_2", "변심", 10_000, "k1", null).responseText()).contains("\"balanceAmount\":20000");
        assertThat(g.cancel("sim_card_2", "변심", 20_001, "k2", null).httpStatus()).isEqualTo(403);
        assertThat(g.cancel("sim_card_2", "변심", 20_000, "k3", null).responseText()).contains("\"status\":\"CANCELED\"");
        assertThat(g.cancel("없는키", "변심", 1, "k4", null).httpStatus()).isEqualTo(404);
        assertThat(g.lookup("sim_card_2").responseText()).contains("\"balanceAmount\":0");
    }
}
