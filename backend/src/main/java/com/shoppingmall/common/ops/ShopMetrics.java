package com.shoppingmall.common.ops;

import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import com.shoppingmall.payment.gateway.GatewayResponse;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * 쇼핑몰 운영 지표(관측·경보 1단계, 2026-12-24 ◆). Prometheus 이름은 점이 밑줄로 바뀌고 카운터는 _total이 붙음.
 * 지표 주소는 내부 포트(management.server.port)에만 열고, 값에는 개인정보·주문번호를 넣지 않음(꼬리표는 정해진 몇 가지 값만).
 * 경보 규칙과 SLO는 backend/ops/prometheus/rules.yml.
 */
@Component
public class ShopMetrics {

    private final MeterRegistry registry;

    /** 지표 저장소를 받고, 쓸 카운터·타이머를 값 0으로 미리 만들어 둔다 */
    public ShopMetrics(MeterRegistry registry) {
        this.registry = registry;
        // 서버가 켜질 때 0으로 미리 만듦(2026-12-24 측정에서 찾음): 첫 실패 때 처음 생긴 줄은 Prometheus가 '0에서 30으로 늘었다'가 아니라
        // '처음부터 30'으로 봐서 increase()가 0이 되고, 로그인 실패 30번에도 경보가 안 울렸음
        for (String r : new String[] {"SUCCESS", "NO_ACCOUNT", "WRONG_PASSWORD", "LOCKED", "SUSPENDED"}) counter("shop.member.login", "회원 로그인 결과", "result", r);
        for (String r : new String[] {"PAID", "WAITING_DEPOSIT", "FAILED", "IN_PROGRESS", "ERROR"}) counter("shop.payment.confirm", "결제 승인 요청 결과", "status", r);
        for (String r : new String[] {"PLACED", "REPLAYED", "NOT_ENOUGH_STOCK", "ERROR"}) counter("shop.order.place", "주문하기 결과", "result", r);
        for (String t : new String[] {"APPROVE", "LOOKUP", "CANCEL", "VOID"})
            for (String r : new String[] {"SUCCESS", "FAILED", "NO_RESPONSE", "ERROR"}) timer(t, r);
    }

    /** 결제대행사 호출 하나: 종류(APPROVE·LOOKUP·CANCEL)와 결과(SUCCESS·FAILED·NO_RESPONSE)별 걸린 시간 */
    public GatewayResponse gateway(String type, Supplier<GatewayResponse> call) {
        long start = System.nanoTime();
        GatewayResponse r = null;
        try {
            r = call.get();
            return r;
        } finally {
            String result = r == null ? "ERROR" : !r.responded() ? "NO_RESPONSE" : r.ok() ? "SUCCESS" : "FAILED";
            timer(type, result).record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
        }
    }

    /** 결제 승인 요청이 끝났을 때 결제 상태(PAID·WAITING_DEPOSIT·FAILED·IN_PROGRESS…, 예외면 ERROR) */
    public void paymentConfirm(String paymentStatus) {
        count("shop.payment.confirm", "결제 승인 요청 결과", "status", paymentStatus == null ? "UNKNOWN" : paymentStatus);
    }

    /** 회원 로그인 결과(SUCCESS·NO_ACCOUNT·WRONG_PASSWORD·LOCKED·SUSPENDED) */
    public void login(String result) {
        count("shop.member.login", "회원 로그인 결과", "result", result);
    }

    /** 주문하기 결과(PLACED·REPLAYED=같은 요청키 다시 보냄, 거절이면 오류 코드) */
    public void order(String result) {
        count("shop.order.place", "주문하기 결과", "result", result);
    }

    /** 지표(name, 꼬리표 tag=value)를 1 늘린다 */
    private void count(String name, String description, String tag, String value) {
        counter(name, description, tag, value).increment();
    }

    /** 이름·설명·꼬리표로 카운터를 찾거나 새로 만든다 */
    private Counter counter(String name, String description, String tag, String value) {
        return Counter.builder(name).description(description).tag(tag, value).register(registry);
    }

    /** 결제대행사 호출 시간 타이머를 종류(type)·결과(result)별로 찾거나 새로 만든다 */
    private Timer timer(String type, String result) {
        return Timer.builder("shop.payment.gateway").description("결제대행사 호출 시간")
                .tag("type", type).tag("result", result).publishPercentileHistogram().register(registry);
    }
}
