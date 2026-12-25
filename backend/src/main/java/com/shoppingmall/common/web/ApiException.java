package com.shoppingmall.common.web;

import org.springframework.http.HttpStatus;

import lombok.Getter;

/** 손님에게 보여 줄 오류. code는 화면이 구분할 영문 이름, message는 그대로 보여 줄 한국어 문장 */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    /** HTTP 상태, 오류 코드, 보여 줄 메시지로 오류를 만든다 */
    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** 400(요청이 잘못됨) 오류를 만든다 */
    public static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    /** 409(지금 상태와 맞지 않음·중복) 오류를 만든다 */
    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    /** 404(찾을 수 없음) 오류를 만든다 */
    public static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }
}
