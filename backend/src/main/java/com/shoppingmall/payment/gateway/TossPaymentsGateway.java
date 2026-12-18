package com.shoppingmall.payment.gateway;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * 토스페이먼츠 코어 API. 시크릿 키는 backend/.env의 TOSS_SECRET_KEY(커밋하지 않음, 결제대행사상점 설명 D179).
 * 인증: "시크릿키:"를 base64로 바꾼 Basic 헤더(토스 문서 결제 연동하기, 2026-12-13 읽음).
 * 결제창(API 개별 연동) 키를 쓴다: 결제수단을 우리가 정해 결제창을 띄우고, 웹훅 서명 검증용 보안 키도 이 키에만 있다.
 */
@Component
public class TossPaymentsGateway implements PaymentGateway {

    private static final String BASE = "https://api.tosspayments.com/v1/payments";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String authorization;

    public TossPaymentsGateway(@Value("${TOSS_SECRET_KEY:}") String secretKey) {
        this.authorization = "Basic " + Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public GatewayResponse confirm(String paymentKey, String orderId, int amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentKey", paymentKey);
        body.put("orderId", orderId);
        body.put("amount", amount);
        return post(BASE + "/confirm", body, null);
    }

    @Override
    public GatewayResponse cancel(String paymentKey, String reason, Integer amount, String idempotencyKey, RefundAccount account) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cancelReason", reason);
        if (amount != null) body.put("cancelAmount", amount);   // 비우면 전체 취소(입금 전 가상계좌 VOID, 결제 조건 99)
        if (account != null)
            body.put("refundReceiveAccount", Map.of("bank", account.bankCode(), "accountNumber", account.accountNumber(),
                    "holderName", account.holderName()));
        return post(BASE + "/" + enc(paymentKey) + "/cancel", body, idempotencyKey);
    }

    @Override
    public GatewayResponse lookup(String paymentKey) {
        String url = BASE + "/" + enc(paymentKey);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Authorization", authorization).GET().build();
        return send(req, "GET " + url);
    }

    private GatewayResponse post(String url, Map<String, Object> body, String idempotencyKey) {
        String text = json.writeValueAsString(body);
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Authorization", authorization).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(text));
        if (idempotencyKey != null) b.header("Idempotency-Key", idempotencyKey);
        return send(b.build(), "POST " + url + "\n" + text);
    }

    private GatewayResponse send(HttpRequest req, String requestText) {
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new GatewayResponse(true, res.statusCode(), requestText, res.body());
        } catch (IOException e) {
            return GatewayResponse.noResponse(requestText);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return GatewayResponse.noResponse(requestText);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
