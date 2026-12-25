package com.shoppingmall.agent;

import java.util.*;
import com.shoppingmall.admin.*;
import com.shoppingmall.common.web.ApiException;
import org.springframework.http.HttpStatus;

/** AI 운영 에이전트가 함께 쓰는 모양 모음(에이전트 종류·발견·평가·보고서). */
final class Operations {
    /** 운영 에이전트 종류. 이름과, 쓰려면 볼 권한이 있어야 하는 메뉴 목록을 가짐. */
    enum Role {
        RECONCILE("거래 정합성 감사관", Menu.ORDER, Menu.PAYMENT, Menu.STOCK, Menu.MEMBER, Menu.RETURN, Menu.DELIVERY),
        SECURITY("AI 보안 관제관", Menu.ADMIN),
        GOVERNANCE("AI 행동 감사관", Menu.ADMIN),
        RECOVERY("주문 복구", Menu.ORDER, Menu.PAYMENT, Menu.STOCK, Menu.MEMBER, Menu.RETURN, Menu.DELIVERY),
        INCIDENT("장애 원인 분석", Menu.ORDER, Menu.PAYMENT, Menu.STOCK, Menu.MEMBER, Menu.RETURN, Menu.DELIVERY),
        PRIVACY("개인정보 보호", Menu.MEMBER),
        RELEASE("배포 안전 검증"), TWIN("디지털 트윈");

        final String title;
        final List<Menu> menus;
        /** 화면 이름과 필요한 메뉴 목록을 받아 둠. */
        Role(String title, Menu... menus) {
            this.title = title;
            this.menus = List.of(menus);
        }
        /** 실험용 에이전트(배포 안전 검증·디지털 트윈·주문 복구)면 true. 운영 환경에서는 쓸 수 없음. */
        boolean experiment() { return this == RELEASE || this == TWIN || this == RECOVERY; }
        /** 관리자가 이 에이전트를 쓸 수 있는지 확인함(관리자 메뉴·필요한 메뉴 보기 권한, 운영 환경의 실험용 금지, 주문 복구는 결제 수정 권한도). */
        boolean allowed(AdminPrincipal user, boolean prod) {
            return user.can(Menu.ADMIN, Task.VIEW) && !(prod && experiment())
                    && menus.stream().allMatch(m -> user.can(m, Task.VIEW))
                    && (this != RECOVERY || user.can(Menu.PAYMENT, Task.EDIT));
        }
        /** 쓸 수 없으면 403(권한 없음) 오류를 냄. */
        void check(AdminPrincipal user, boolean prod) {
            if (!allowed(user, prod)) throw new ApiException(HttpStatus.FORBIDDEN, "NO_PERMISSION", "운영 권한 또는 실행 환경을 확인하세요");
        }
        /** 글(대소문자 무시)로 에이전트 종류를 찾음. 없으면 400 오류. */
        static Role parse(String code) {
            return Arrays.stream(values()).filter(v -> v.name().equalsIgnoreCase(code)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("UNKNOWN_AGENT", "등록되지 않은 에이전트입니다"));
        }
    }

    /** 점검에서 찾은 문제 하나(주문 번호·코드·심각도·근거·권고). */
    record Finding(Long orderId, String code, String severity, String evidence, String advice) {}
    /** AI 행동 감사 평가 하나(도구 호출 번호·규칙·결과). */
    record Evaluation(Long callId, String rule, String result) {}
    /** 에이전트 실행 보고서. 확인한 사실(facts)·발견(findings)·평가(evaluations)를 모음. */
    static final class Report {
        public final Map<String,Object> facts = new LinkedHashMap<>();
        public final List<Finding> findings = new ArrayList<>();
        public final List<Evaluation> evaluations = new ArrayList<>();
        /** 심각도 HIGH인 발견을 하나 더함. */
        void flag(String code, String evidence, String advice) {
            findings.add(new Finding(null, code, "HIGH", evidence, advice));
        }
    }
}
