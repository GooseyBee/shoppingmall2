package com.shoppingmall.common;

import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/**
 * 운영(prod) 서버를 켤 때 필수 값을 확인한다(설계 D325, 사용자 결정 2026-12-23).
 * 하나라도 비었거나 개발용 값이 남아 있으면 서버를 켜지 않는다. 무엇이 문제인지 한꺼번에 알려 줌
 */
@Component
@Profile("prod")
public class ProdSettingsCheck {

    private final Environment env;

    /** 설정 값을 읽을 Environment를 받는다 */
    public ProdSettingsCheck(Environment env) {
        this.env = env;
    }

    /** 서버가 켜질 때 한 번: 문제가 하나라도 있으면 모두 모아 오류를 던져 서버를 켜지 않는다 */
    @PostConstruct
    void check() {
        List<String> problems = problems(env);
        if (!problems.isEmpty()) throw new IllegalStateException("운영 설정이 모자랍니다: " + String.join(" / ", problems));
    }

    /** 운영 설정 문제 목록을 만든다: 허용 IP·2단계 인증·쿠키·프록시·지표 포트·AI 상담 키·사진 폴더·토스 키를 확인 */
    static List<String> problems(Environment env) {
        List<String> p = new ArrayList<>();
        if (blank(env.getProperty("admin.allowed-ips"))) p.add("ADMIN_ALLOWED_IPS가 비어 있음(비우면 모든 IP가 관리자 화면에 들어옴)");
        if (!blank(env.getProperty("admin.two-factor-dev-code"))) p.add("ADMIN_TWO_FACTOR_DEV_CODE를 비워야 함(개발용 2단계 번호)");
        if (!"true".equals(env.getProperty("admin.two-factor-required"))) p.add("관리자 2단계 인증이 꺼져 있음");
        if (!"true".equals(env.getProperty("server.servlet.session.cookie.secure"))) p.add("세션 쿠키 secure가 꺼져 있음");
        if (blank(env.getProperty("server.forward-headers-strategy"))) p.add("server.forward-headers-strategy가 없음(프록시 뒤에서 IP가 틀어짐)");
        // 운영 지표는 내부 포트·내부 주소에만(관측·경보 1단계 ◆). 손님 포트와 같거나 밖으로 열리면 켜지 않음
        String mPort = env.getProperty("management.server.port");
        if (mPort == null || mPort.equals(env.getProperty("server.port", "8080"))) p.add("운영 지표가 손님 포트에 열림(management.server.port)");
        if (!"127.0.0.1".equals(env.getProperty("management.server.address"))) p.add("운영 지표 주소가 127.0.0.1이 아님(management.server.address)");
        // AI 상담(에이전트 구현 플랜 5단계): 켰으면 환경·에이전트 번호와 키가 있어야 함. 운영은 ant 로그인 대신 비밀 저장소의 API 키 ◆
        if ("true".equals(env.getProperty("agent.enabled")) && "local".equals(env.getProperty("agent.mode")))
            p.add("AGENT_MODE=local은 개발용 연습 상담이라 운영에서 쓸 수 없음");
        else if ("true".equals(env.getProperty("agent.enabled"))) {
            if (blank(env.getProperty("agent.environment-id"))) p.add("AGENT_ENVIRONMENT_ID가 비어 있음(AI 상담을 켰음)");
            if (blank(env.getProperty("agent.customer-agent-id"))) p.add("AGENT_CUSTOMER_ID가 비어 있음(AI 상담을 켰음)");
            if (blank(env.getProperty("agent.admin-agent-id"))) p.add("AGENT_ADMIN_ID가 비어 있음(AI 상담을 켰음)");
            if (blank(env.getProperty("ANTHROPIC_API_KEY"))) p.add("ANTHROPIC_API_KEY가 비어 있음(AI 상담을 켰음, 서버 비밀 저장소에 둠)");
            // 요금 한도에 닿았을 때 개발용 연습 상담이 손님에게 답하지 않게(교차 검토 03 ◆ 2027-01-01)
            if (!"off".equals(env.getProperty("agent.budget.fallback"))) p.add("AGENT_BUDGET_FALLBACK=off여야 함(한도에 닿으면 연습 상담 대신 거절)");
        }
        // 가짜 결제 승인기는 개발 PC 전용(◆ 2027-01-01). 운영은 toss만
        if (!"toss".equals(env.getProperty("payment.mode", "toss"))) p.add("PAYMENT_MODE는 운영에서 toss여야 함(simulated는 돈이 움직이지 않는 개발용)");
        String img = env.getProperty("SHOP_STATIC_DIR");
        if (blank(img)) p.add("SHOP_STATIC_DIR가 비어 있음(상품 사진 폴더, 사진은 jar에 없음)");
        else if (!java.nio.file.Files.isDirectory(java.nio.file.Path.of(img, "shop", "img"))) p.add("SHOP_STATIC_DIR 안에 shop/img 폴더가 없음: " + img);
        for (String key : List.of("TOSS_CLIENT_KEY", "TOSS_SECRET_KEY"))
            if (blank(env.getProperty(key))) p.add(key + "가 비어 있음");
        return p;
    }

    /** null이거나 빈 글이면 true */
    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
