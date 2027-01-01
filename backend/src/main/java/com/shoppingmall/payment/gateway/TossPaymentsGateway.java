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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * 토스페이먼츠 코어 API. 시크릿 키는 backend/.env의 TOSS_SECRET_KEY(커밋하지 않음, 결제대행사상점 설명 D179).
 * 인증: "시크릿키:"를 base64로 바꾼 Basic 헤더(토스 문서 결제 연동하기, 2026-12-13 읽음).
 * 결제창(API 개별 연동) 키를 쓴다: 결제수단을 우리가 정해 결제창을 띄우고, 웹훅 서명 검증용 보안 키도 이 키에만 있다.
 */
@Component
@ConditionalOnProperty(name = "payment.mode", havingValue = "toss", matchIfMissing = true)   // 개발 전용 가짜 결제(simulated)를 켜면 빠짐
public class TossPaymentsGateway implements PaymentGateway {

    private static final String BASE = "https://api.tosspayments.com/v1/payments";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String authorization;

    /** 시크릿 키로 토스 API에 보낼 Basic 인증 헤더 값을 만들어 둠 */
    public TossPaymentsGateway(@Value("${TOSS_SECRET_KEY:}") String secretKey) {
        this.authorization = "Basic " + Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));
    }

    /** 결제 승인 요청(POST /v1/payments/confirm): paymentKey·orderId·금액을 보냄 */
    @Override
    public GatewayResponse confirm(String paymentKey, String orderId, int amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentKey", paymentKey);
        body.put("orderId", orderId);
        body.put("amount", amount);
        return post(BASE + "/confirm", body, null);
    }

    /** 결제 취소 요청(POST /v1/payments/{paymentKey}/cancel): 사유·금액(비우면 전체)·환불 계좌를 보내고 멱등키를 헤더에 붙임 */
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

    /** 결제 조회 요청(GET /v1/payments/{paymentKey}) */
    @Override
    public GatewayResponse lookup(String paymentKey) {
        String url = BASE + "/" + enc(paymentKey);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Authorization", authorization).GET().build();
        return send(req, "GET " + url);
    }

    /** JSON 본문으로 POST 요청을 만들어 보냄. 멱등키가 있으면 Idempotency-Key 헤더에 넣음 */
    private GatewayResponse post(String url, Map<String, Object> body, String idempotencyKey) {
        String text = json.writeValueAsString(body);
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Authorization", authorization).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(text));
        if (idempotencyKey != null) b.header("Idempotency-Key", idempotencyKey);
        return send(b.build(), "POST " + url + "\n" + text);
    }

    /** 요청을 보내고 응답(상태 코드·본문)을 GatewayResponse로 돌려줌. 연결 오류·중단이면 '응답 없음'으로 돌려줌 */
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

    /** 주소에 넣을 값을 URL 인코딩함 */
    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
