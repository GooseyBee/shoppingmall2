package com.shoppingmall.payment.gateway;

/**
 * 대행사 응답 하나. responded=false면 응답을 못 받음(시간 초과·연결 끊김) → 결과는 재조회로 정한다(조건 97·233).
 * requestText·responseText는 결제대행사요청 표에 암호화해 남기는 원문.
 */
public record GatewayResponse(boolean responded, int httpStatus, String requestText, String responseText) {

    /** 응답을 받았고 HTTP 상태가 2xx(성공)인지 */
    public boolean ok() {
        return responded && httpStatus >= 200 && httpStatus < 300;
    }

    /** 응답을 못 받았을 때(시간 초과·연결 끊김)의 응답 값을 만듦 */
    public static GatewayResponse noResponse(String requestText) {
        return new GatewayResponse(false, 0, requestText, null);
    }
}
