package com.shoppingmall.payment;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

import com.shoppingmall.payment.gateway.GatewayResponse;
import com.shoppingmall.payment.gateway.PaymentGateway;

import tools.jackson.databind.json.JsonMapper;

/**
 * 자동 시험용 가짜 대행사(5-4 ★2). 토스 응답과 같은 모양의 JSON을 돌려준다(필드 이름은 토스 코어 API 문서, 2026-12-13 읽음).
 * 결제 하나의 상태를 paymentKey로 기억하고, 시험이 다음 응답 방식을 정할 수 있다.
 */
public class FakeGateway implements PaymentGateway {

    public enum Mode { CARD, EASY_KAKAO, VIRTUAL_ACCOUNT, ERROR, NO_RESPONSE }

    private final JsonMapper json = JsonMapper.builder().build();
    public final Map<String, Map<String, Object>> payments = new HashMap<>();
    public final List<String> calls = new ArrayList<>();
    public Mode confirmMode = Mode.CARD;
    /** 승인 금액을 일부러 다르게(조건 95 시험) */
    public Integer approveAmountOverride;
    public boolean cancelNoResponse;
    public RefundAccount lastRefundAccount;
    public String lastCancelReason;
    public boolean voidFails;
    /** 부분·전체 취소를 대행사가 거절(5-12 다시 시도 시험) */
    public boolean cancelFails;
    public final List<String> cancelKeys = new ArrayList<>();
    /** 가상계좌 취소 응답에 바로 실을 환불 상태(기본 처리중, D292 시험) */
    public String vaRefundStatus = "PENDING";

    public synchronized void reset() {
        payments.clear();
        calls.clear();
        confirmMode = Mode.CARD;
        approveAmountOverride = null;
        cancelNoResponse = false;
        lastRefundAccount = null;
        lastCancelReason = null;
        voidFails = false;
        cancelFails = false;
        cancelKeys.clear();
        vaRefundStatus = "PENDING";
    }

    @Override
    public synchronized GatewayResponse confirm(String paymentKey, String orderId, int amount) {
        calls.add("confirm " + paymentKey);
        String req = "POST confirm " + paymentKey + " " + orderId + " " + amount;
        if (confirmMode == Mode.ERROR)
            return new GatewayResponse(true, 400, req, "{\"code\":\"REJECT_CARD_COMPANY\",\"message\":\"카드사에서 거절했습니다\"}");
        int total = approveAmountOverride != null ? approveAmountOverride : amount;
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("paymentKey", paymentKey);
        p.put("orderId", orderId);
        p.put("mId", "shopmid10");
        p.put("totalAmount", total);
        p.put("balanceAmount", total);
        p.put("isPartialCancelable", true);
        p.put("cancels", new ArrayList<>());
        switch (confirmMode) {
            case VIRTUAL_ACCOUNT -> {
                p.put("method", "가상계좌");
                p.put("status", "WAITING_FOR_DEPOSIT");
                p.put("virtualAccount", new LinkedHashMap<>(Map.of("bankCode", "88", "accountNumber", "X1234567890123",
                        "dueDate", dueDate(), "refundStatus", "NONE")));
            }
            case EASY_KAKAO -> {
                p.put("method", "간편결제");
                p.put("status", "DONE");
                p.put("approvedAt", now());
                p.put("easyPay", Map.of("provider", "카카오페이", "amount", total, "discountAmount", 0));
            }
            default -> {
                p.put("method", "카드");
                p.put("status", "DONE");
                p.put("approvedAt", now());
                p.put("card", Map.of("issuerCode", "61", "cardType", "신용", "amount", total, "number", "43301234****123*",
                        "installmentPlanMonths", 0, "isInterestFree", false, "approveNo", "00000000"));
                p.put("receipt", Map.of("url", "https://example.com/receipt/" + paymentKey));
            }
        }
        payments.put(paymentKey, p);
        if (confirmMode == Mode.NO_RESPONSE) {
            p.put("method", "카드");
            p.put("status", "DONE");
            p.put("approvedAt", now());
            p.put("card", Map.of("issuerCode", "61", "cardType", "체크", "amount", total, "number", "43301234****123*",
                    "installmentPlanMonths", 0, "isInterestFree", false, "approveNo", "00000001"));
            return GatewayResponse.noResponse(req);
        }
        return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
    }

    /** 가상계좌에 입금(토스 테스트 결제내역의 입금 처리와 같은 일) */
    public synchronized void deposit(String paymentKey) {
        var p = payments.get(paymentKey);
        p.put("status", "DONE");
        p.put("approvedAt", now());
        @SuppressWarnings("unchecked") var va = (Map<String, Object>) p.get("virtualAccount");
        va.put("depositorName", "홍길동");
    }

    @Override
    @SuppressWarnings("unchecked")
    public synchronized GatewayResponse cancel(String paymentKey, String reason, Integer amount, String idempotencyKey, RefundAccount account) {
        calls.add("cancel " + paymentKey + " " + amount);
        lastRefundAccount = account;
        lastCancelReason = reason;
        var p = payments.get(paymentKey);
        if (amount == null) {
            // 입금 전 가상계좌 전체 취소(VOID): 계좌 정보 없이 닫힘
            String req = "POST cancel " + paymentKey + " (VOID)";
            if (voidFails) return new GatewayResponse(true, 400, req, "{\"code\":\"NOT_CANCELABLE_PAYMENT\",\"message\":\"취소할 수 없는 결제입니다\"}");
            p.put("status", "CANCELED");
            return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
        }
        String req = "POST cancel " + paymentKey + " " + amount;
        cancelKeys.add(idempotencyKey);
        if (cancelFails) return new GatewayResponse(true, 400, req, "{\"code\":\"FAILED_INTERNAL_SYSTEM_PROCESSING\",\"message\":\"내부 시스템 처리 작업이 실패했습니다\"}");
        int balance = ((Number) p.get("balanceAmount")).intValue();
        if (amount > balance)
            return new GatewayResponse(true, 403, req, "{\"code\":\"NOT_CANCELABLE_AMOUNT\",\"message\":\"취소할 수 없는 금액입니다\"}");
        balance -= amount;
        p.put("balanceAmount", balance);
        p.put("status", balance == 0 ? "CANCELED" : "PARTIAL_CANCELED");
        ((List<Object>) p.get("cancels")).add(Map.of("transactionKey", "tx-" + UUID.randomUUID(), "cancelAmount", amount,
                "cancelReason", reason, "canceledAt", now(), "cardDiscountAmount", 0, "transferDiscountAmount", 0,
                "easyPayDiscountAmount", 0));
        if (p.get("virtualAccount") instanceof Map<?, ?> va) ((Map<String, Object>) va).put("refundStatus", vaRefundStatus);
        if (cancelNoResponse) return GatewayResponse.noResponse(req);
        return new GatewayResponse(true, 200, req, json.writeValueAsString(p));
    }

    @Override
    public synchronized GatewayResponse lookup(String paymentKey) {
        calls.add("lookup " + paymentKey);
        var p = payments.get(paymentKey);
        if (p == null) return new GatewayResponse(true, 404, "GET " + paymentKey, "{\"code\":\"NOT_FOUND_PAYMENT\",\"message\":\"없음\"}");
        return new GatewayResponse(true, 200, "GET " + paymentKey, json.writeValueAsString(p));
    }

    /** 토스처럼 입금기한을 대행사가 정함. 일부러 정책(1440분)보다 47초 짧게 해서, 서버가 이 값을 그대로 저장하는지 본다 */
    public static String dueDate() {
        return OffsetDateTime.now(ZoneId.of("Asia/Seoul")).withNano(0).plusMinutes(1440).minusSeconds(47).toString();
    }

    private static String now() {
        return OffsetDateTime.now(ZoneId.of("Asia/Seoul")).withNano(0).toString();
    }
}
