package com.shoppingmall.agent;

import java.util.*;
import com.shoppingmall.admin.*;
import com.shoppingmall.common.web.ApiException;
import org.springframework.http.HttpStatus;

final class Operations {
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
        Role(String title, Menu... menus) {
            this.title = title;
            this.menus = List.of(menus);
        }
        boolean experiment() { return this == RELEASE || this == TWIN || this == RECOVERY; }
        boolean allowed(AdminPrincipal user, boolean prod) {
            return user.can(Menu.ADMIN, Task.VIEW) && !(prod && experiment())
                    && menus.stream().allMatch(m -> user.can(m, Task.VIEW))
                    && (this != RECOVERY || user.can(Menu.PAYMENT, Task.EDIT));
        }
        void check(AdminPrincipal user, boolean prod) {
            if (!allowed(user, prod)) throw new ApiException(HttpStatus.FORBIDDEN, "NO_PERMISSION", "운영 권한 또는 실행 환경을 확인하세요");
        }
        static Role parse(String code) {
            return Arrays.stream(values()).filter(v -> v.name().equalsIgnoreCase(code)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("UNKNOWN_AGENT", "등록되지 않은 에이전트입니다"));
        }
    }

    record Finding(Long orderId, String code, String severity, String evidence, String advice) {}
    record Evaluation(Long callId, String rule, String result) {}
    static final class Report {
        public final Map<String,Object> facts = new LinkedHashMap<>();
        public final List<Finding> findings = new ArrayList<>();
        public final List<Evaluation> evaluations = new ArrayList<>();
        void flag(String code, String evidence, String advice) {
            findings.add(new Finding(null, code, "HIGH", evidence, advice));
        }
    }
}
