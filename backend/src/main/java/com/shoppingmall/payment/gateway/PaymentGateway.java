package com.shoppingmall.payment.gateway;

/**
 * 결제 대행사에 보내는 요청. 응답은 원문 그대로 돌려주고 해석은 결제 서비스가 한다.
 * 실제는 토스페이먼츠(TossPaymentsGateway), 자동 시험은 가짜 대행사로 바꿔 끼운다(5-4 ★2).
 */
public interface PaymentGateway {

    /** 결제 승인(토스 POST /v1/payments/confirm). orderId = 우리 결제요청키 */
    GatewayResponse confirm(String paymentKey, String orderId, int amount);

    /**
     * 결제 취소(토스 POST /v1/payments/{paymentKey}/cancel). idempotencyKey = 우리 취소요청키(멱등키 헤더).
     * refundAccount는 입금된 가상계좌를 돌려줄 때만(은행코드·계좌번호·예금주), 아니면 null.
     */
    GatewayResponse cancel(String paymentKey, String reason, Integer amount, String idempotencyKey, RefundAccount refundAccount);

    /** 결과 재조회(토스 GET /v1/payments/{paymentKey}) */
    GatewayResponse lookup(String paymentKey);

    /** 가상계좌 환불 때 돈을 돌려받을 계좌(은행코드·계좌번호·예금주)를 담는 묶음. */
    record RefundAccount(String bankCode, String accountNumber, String holderName) {
    }
}
