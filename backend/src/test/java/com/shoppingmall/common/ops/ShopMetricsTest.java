package com.shoppingmall.common.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.payment.gateway.GatewayResponse;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/** 운영 지표(관측·경보 1단계): 로그인 실패가 이유별로 세어지고, 지표 주소는 손님 포트에 없음 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ShopMetricsTest {

    @Autowired MockMvc mvc;
    @Autowired MeterRegistry registry;

    /** 로그인 지표에서 결과(result)별로 지금까지 센 횟수를 돌려줌. 아직 없으면 0 */
    double logins(String result) {
        var c = registry.find("shop.member.login").tag("result", result).counter();
        return c == null ? 0 : c.count();
    }

    /** 없는 아이디로 로그인하면 NO_ACCOUNT 로그인 지표가 1 늘어나야 함 */
    @Test
    void 없는_아이디로_로그인하면_NO_ACCOUNT가_하나_늘어남() throws Exception {
        double before = logins("NO_ACCOUNT");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"metrics-no-such-id\",\"password\":\"Wrong12345!\"}"));
        assertThat(logins("NO_ACCOUNT")).isEqualTo(before + 1);
    }

    /** 손님 포트로 /actuator 주소들을 부르면 열리지 않고 401·403·404 중 하나가 나와야 함 */
    @Test
    void 손님_포트에는_지표_주소가_없음() throws Exception {
        for (String u : new String[] {"/actuator/prometheus", "/actuator/health", "/actuator/env", "/actuator"}) {
            assertThat(mvc.perform(get(u)).andReturn().getResponse().getStatus()).as(u).isIn(401, 403, 404);
        }
    }

    /** 결제대행사 호출(승인·조회·취소)이 성공·응답없음·실패·예외별로 시간 기록이 하나씩 남아야 함 */
    @Test
    void 결제대행사_호출은_결과별로_시간이_남음() {
        var reg = new SimpleMeterRegistry();
        var m = new ShopMetrics(reg);
        m.gateway("APPROVE", () -> new GatewayResponse(true, 200, "", "{}"));
        m.gateway("APPROVE", () -> GatewayResponse.noResponse(""));
        m.gateway("LOOKUP", () -> new GatewayResponse(true, 500, "", "{}"));
        try {
            m.gateway("CANCEL", () -> { throw new IllegalStateException("끊김"); });
        } catch (IllegalStateException expected) {
            // 예외는 그대로 올라가고 시간은 ERROR로 남음
        }
        assertThat(reg.find("shop.payment.gateway").tag("type", "APPROVE").tag("result", "SUCCESS").timer().count()).isEqualTo(1);
        assertThat(reg.find("shop.payment.gateway").tag("type", "APPROVE").tag("result", "NO_RESPONSE").timer().count()).isEqualTo(1);
        assertThat(reg.find("shop.payment.gateway").tag("type", "LOOKUP").tag("result", "FAILED").timer().count()).isEqualTo(1);
        assertThat(reg.find("shop.payment.gateway").tag("type", "CANCEL").tag("result", "ERROR").timer().count()).isEqualTo(1);
    }

    /** 서버가 켜질 때 로그인·결제 지표가 0으로 미리 만들어져 있어야 함 */
    @Test
    void 서버가_켜질_때_지표가_0으로_미리_있음() {
        var reg = new SimpleMeterRegistry();
        new ShopMetrics(reg);
        assertThat(reg.find("shop.member.login").tag("result", "NO_ACCOUNT").counter().count()).isZero();
        assertThat(reg.find("shop.payment.confirm").tag("status", "FAILED").counter()).isNotNull();
        assertThat(reg.find("shop.payment.gateway").tag("type", "APPROVE").tag("result", "NO_RESPONSE").timer()).isNotNull();
    }
}
