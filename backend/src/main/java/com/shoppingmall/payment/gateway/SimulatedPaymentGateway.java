package com.shoppingmall.payment.gateway;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 개발 PC 전용 가짜 결제 대행사(◆ 2027-01-01). 토스 결제창은 사람이 브라우저에서 눌러야 해서,
 * 프로그램 손님(AI 손님)이 결제를 끝낼 수 있도록 승인·취소·조회를 규칙대로 돌려준다. 돈은 움직이지 않는다.
 * - 켜는 법: payment.mode=simulated (기본은 toss). 운영(prod)에서는 만들어지지 않고, 운영 설정 검사도 막는다.
 * - 결과는 paymentKey의 머리말로 정한다(무작위 없음): sim_card_… 카드 승인, sim_easy_… 간편결제 승인, sim_fail_… 카드사 거절.
 *   그 밖의 키는 "없는 결제"로 거절한다.
 * - 응답 모양은 자동 시험의 가짜 대행사(test FakeGateway)와 같은 토스 필드 이름을 쓴다.
 * - 가려내기: 이 승인기의 결제는 provider_payment_key가 sim_으로 시작한다. 개발 DB의 매출 통계에는 함께 들어간다(통계에서 빼려면 이 머리말로).
 * - 기억은 메모리에만 둔다. 서버를 다시 켜면 앞 결제는 조회되지 않는다(취소는 "없는 결제"로 거절됨).
 */
@Slf4j
@Component
@Profile("!prod")
@ConditionalOnProperty(name = "payment.mode", havingValue = "simulated")
public class SimulatedPaymentGateway implements PaymentGateway {

    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, Map<String, Object>> payments = new ConcurrentHashMap<>();

    /** 자동 시험용(주소 확인 없이) */
    public SimulatedPaymentGateway() {
    }

    /**
     * 서버에서 만들어질 때: 프로필 이름이 prod가 아니어도(없음·production 등) 운영 DB에 붙지 않게, 허용 조건을 한 번 더 확인함(교차 검토 04).
     * DB 주소가 이 PC(localhost·127.0.0.1)가 아니거나 프로필 이름에 prod가 들어 있으면 서버를 켜지 않음.
     */
    @Autowired
    public SimulatedPaymentGateway(Environment env) {
        String problem = notAllowed(env.getProperty("spring.datasource.url", ""), env.getActiveProfiles());
        if (problem != null) throw new IllegalStateException("가짜 결제(payment.mode=simulated)를 켤 수 없습니다: " + problem);
        log.warn("★ 가짜 결제 승인기가 켜졌습니다(payment.mode=simulated). 돈이 움직이지 않는 개발용입니다. 결제키가 sim_으로 시작하는 결제가 이 승인기의 것입니다.");
    }

    /** 가짜 결제를 켜면 안 되는 까닭(없으면 null) */
    public static String notAllowed(String datasourceUrl, String[] profiles) {
        for (String p : profiles)
            if (p.toLowerCase(Locale.ROOT).contains("prod")) return "프로필 " + p + "은 운영입니다";
        Matcher m = Pattern.compile("^jdbc:[a-z0-9]+://([^:/?]+)").matcher(datasourceUrl == null ? "" : datasourceUrl);
        String host = m.find() ? m.group(1) : "";
        if (!host.equals("localhost") && !host.equals("127.0.0.1")) return "DB 주소가 이 PC가 아닙니다(" + (host.isEmpty() ? "알 수 없음" : host) + ")";
        return null;
    }

    private static final String NOT_FOUND = "{\"code\":\"NOT_FOUND_PAYMENT\",\"message\":\"존재하지 않는 결제 정보입니다(가짜 결제)\"}";

    @Override
    public synchronized GatewayResponse confirm(String paymentKey, String orderId, int amount) {
        String req = "SIMULATED confirm " + paymentKey + " " + orderId + " " + amount;
        if (paymentKey == null) return new GatewayResponse(true, 404, req, NOT_FOUND);
        if (paymentKey.startsWith("sim_fail_"))
            return new GatewayResponse(true, 400, req, "{\"code\":\"REJECT_CARD_COMPANY\",\"message\":\"카드사에서 거절했습니다(가짜 결제)\"}");
        boolean easy = paymentKey.startsWith("sim_easy_");
        if (!easy && !paymentKey.startsWith("sim_card_")) return new GatewayResponse(true, 404, req, NOT_FOUND);
        Map<String, Object> done = payments.get(paymentKey);
        if (done != null) {     // 같은 키로 다시 오면 금액이 같을 때만 같은 답(토스의 중복 승인과 같은 쪽으로)
            if (!Integer.valueOf(amount).equals(done.get("totalAmount")) || !orderId.equals(done.get("orderId")))
                return new GatewayResponse(true, 400, req, "{\"code\":\"ALREADY_PROCESSED_PAYMENT\",\"message\":\"이미 처리된 결제입니다(가짜 결제)\"}");
            return new GatewayResponse(true, 200, req, json.writeValueAsString(done));
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("paymentKey", paymentKey);
        p.put("orderId", orderId);
        p.put("mId", "simulated");
        p.put("totalAmount", amount);
        p.put("balanceAmount", amount);
        p.put("isPartialCancelable", true);
        p.put("cancels", new ArrayList<>());
        p.put("status", "DONE");
        p.put("approvedAt", now());
        if (easy) {
            p.put("method", "간편결제");
            p.put("easyPay", Map.of("provider", "카카오페이", "amount", amount, "discountAmount", 0));
        } else {
            p.put("method", "카드");
            p.put("card", Map.of("issuerCode", "61", "cardType", "신용", "amount", amount, "number", "00000000****000*",
                    "installmentPlanMonths", 0, "isInterestFree", false, "approveNo", "00000000"));
        }
        payments.put(paymentKey, p);
        return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
    }

    @Override
    @SuppressWarnings("unchecked")
    public synchronized GatewayResponse cancel(String paymentKey, String reason, Integer amount, String idempotencyKey, RefundAccount refundAccount) {
        String req = "SIMULATED cancel " + paymentKey + " " + amount;
        Map<String, Object> p = paymentKey == null ? null : payments.get(paymentKey);
        if (p == null) return new GatewayResponse(true, 404, req, NOT_FOUND);
        List<Object> cancels = (List<Object>) p.get("cancels");
        for (Object c : cancels)    // 같은 멱등키로 다시 오면 돈을 두 번 빼지 않고 같은 답
            if (idempotencyKey != null && idempotencyKey.equals(((Map<String, Object>) c).get("idempotencyKey")))
                return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
        int balance = ((Number) p.get("balanceAmount")).intValue();
        int take = amount == null ? balance : amount;
        if (take <= 0 || take > balance)
            return new GatewayResponse(true, 403, req, "{\"code\":\"NOT_CANCELABLE_AMOUNT\",\"message\":\"취소할 수 없는 금액입니다(가짜 결제)\"}");
        balance -= take;
        p.put("balanceAmount", balance);
        p.put("status", balance == 0 ? "CANCELED" : "PARTIAL_CANCELED");
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("transactionKey", "simtx-" + UUID.randomUUID());
        c.put("cancelAmount", take);
        c.put("cancelReason", reason);
        c.put("canceledAt", now());
        c.put("cardDiscountAmount", 0);
        c.put("transferDiscountAmount", 0);
        c.put("easyPayDiscountAmount", 0);
        c.put("idempotencyKey", idempotencyKey);
        cancels.add(c);
        return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
    }

    @Override
    public synchronized GatewayResponse lookup(String paymentKey) {
        Map<String, Object> p = paymentKey == null ? null : payments.get(paymentKey);
        if (p == null) return new GatewayResponse(true, 404, "SIMULATED lookup " + paymentKey, NOT_FOUND);
        return new GatewayResponse(true, 200, "SIMULATED lookup " + paymentKey, json.writeValueAsString(p));
    }

    private static String now() {
        return OffsetDateTime.now(ZoneId.of("Asia/Seoul")).withNano(0).toString();
    }
}
