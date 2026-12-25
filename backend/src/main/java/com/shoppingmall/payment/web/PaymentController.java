package com.shoppingmall.payment.web;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.order.service.CartService;
import com.shoppingmall.order.web.GuestCartCookie;
import com.shoppingmall.order.web.OrderAccess;
import com.shoppingmall.order.web.PendingAddress;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.payment.service.PaymentService.PaymentView;
import com.shoppingmall.payment.service.PaymentService.Started;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 결제하기·승인·재조회·대행사 통지 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService payments;
    private final OrderAccess access;
    private final CartService carts;
    private final com.shoppingmall.common.code.CodeService codes;

    /** 결제창을 띄울 브라우저용 클라이언트 키(공개값). 시크릿 키는 서버 밖으로 내보내지 않는다 */
    @Value("${TOSS_CLIENT_KEY:}")
    private String clientKey;

    /** 결제 시작 요청: 고른 결제수단 코드 */
    public record StartRequest(String paymentMethod) {
    }

    /** 결제 승인 요청: 결제창이 돌려준 paymentKey, orderId(= 결제요청키), 금액 */
    public record ConfirmRequest(String paymentKey, String orderId, Integer amount) {
    }

    /** 환불 계좌 입력 칸의 은행 목록(BANK 코드, 5-16 ◆ 화면용) */
    @GetMapping("/banks")
    public List<Map<String, String>> banks() {
        return codes.names("BANK").entrySet().stream().map(e -> Map.of("code", e.getKey(), "name", e.getValue())).toList();
    }

    /** GET /api/payments/config: 브라우저가 결제창을 띄울 클라이언트 키와 키가 설정됐는지 여부 */
    @GetMapping("/payments/config")
    public Map<String, Object> config() {
        return Map.of("clientKey", clientKey, "configured", !clientKey.isBlank());
    }

    /** 낼 되돌아온 물건 왕복 배송비(조건 182). 없으면 빈 몸 대신 {"amount": null} */
    @GetMapping("/orders/{orderId}/resend-fee")
    public Map<String, Object> resendFee(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        var f = payments.pendingResendFee(orderId);
        return f == null ? java.util.Collections.singletonMap("amount", null) : f;
    }

    /** 왕복 배송비 결제 시작(조건 182). 카드·간편결제 */
    @PostMapping("/orders/{orderId}/resend-fee/payment")
    @ResponseStatus(HttpStatus.CREATED)
    public Started resendFeePayment(@PathVariable long orderId, @RequestBody StartRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.startResendFee(orderId, r.paymentMethod(), req.getRemoteAddr());
    }

    /** POST /api/orders/{orderId}/payments: 내 주문인지 확인한 뒤 결제하기(결제 1줄 준비). 결제창에 넘길 값을 돌려줌 */
    @PostMapping("/orders/{orderId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Started start(@PathVariable long orderId, @RequestBody StartRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.start(orderId, r.paymentMethod(), req.getRemoteAddr());
    }

    /** 결제창 인증이 끝나 successUrl로 돌아온 값(paymentKey, orderId = 결제요청키, amount)으로 승인 */
    @PostMapping("/payments/confirm")
    public PaymentView confirm(@RequestBody ConfirmRequest r, HttpServletRequest req) {
        access.check(req, payments.orderIdOfRequestKey(r.orderId()));
        String token = GuestCartCookie.read(req);
        // 결제 뒤 배송지 변경의 추가배송비 결제면 세션에 둔 새 주소를 함께 넘김(결제 조건 273)
        return payments.confirm(r.orderId(), r.paymentKey(), r.amount(), token == null ? null : carts.guestTokenHash(token),
                PendingAddress.take(req, r.orderId()));
    }

    /** 진행 중 결제를 대행사에 다시 조회(가상계좌 입금 확인 등, 5-4 ★3) */
    @PostMapping("/orders/{orderId}/payments/refresh")
    public PaymentView refresh(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.refresh(orderId);
    }

    /** 토스 웹훅. 본문은 믿지 않고 재조회로 처리하므로 언제나 200으로 받았다고 알린다(조건 123) */
    @PostMapping("/payments/toss/webhook")
    public Map<String, Object> webhook(@RequestBody(required = false) String raw) {
        return Map.of("result", payments.receiveNotification(raw));
    }
}
