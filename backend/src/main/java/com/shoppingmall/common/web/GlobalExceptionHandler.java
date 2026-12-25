package com.shoppingmall.common.web;

import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import lombok.extern.slf4j.Slf4j;

/** 오류를 { "code": ..., "message": ... } 모양으로 돌려준다 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 우리가 던진 ApiException을 그 상태·코드·메시지 그대로 돌려준다 */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> api(ApiException e) {
        return body(e.getStatus(), e.getCode(), e.getMessage());
    }

    /** 입력 검사(@Valid)에 걸린 경우: 처음 걸린 칸 이름과 이유를 400 INVALID_INPUT으로 돌려준다 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException e) {
        var f = e.getBindingResult().getFieldError();
        String msg = f == null ? "입력값을 확인해 주세요" : f.getField() + ": " + f.getDefaultMessage();
        return body(HttpStatus.BAD_REQUEST, "INVALID_INPUT", msg);
    }

    /** 요청 본문(JSON)을 읽을 수 없는 경우: 400 INVALID_INPUT */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException e) {
        return body(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "요청 형식이 올바르지 않습니다");
    }

    /** 동시에 같은 값이 들어와 DB 고유 제약에 걸린 경우(앱 검사를 통과한 뒤 부딪힘) */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> integrity(DataIntegrityViolationException e) {
        log.warn("DB 제약 위반: {}", e.getMostSpecificCause().getMessage());
        return body(HttpStatus.CONFLICT, "CONFLICT", "이미 처리되었거나 중복된 요청입니다. 다시 시도해 주세요");
    }

    /** 같은 줄을 서로 기다리다 DB가 한쪽을 멈춘 경우. 바뀐 것은 모두 되돌아갔으므로 다시 하면 됨 ◆ */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<Map<String, String>> locked(PessimisticLockingFailureException e) {
        log.warn("DB 잠금 실패: {}", e.getMostSpecificCause().getMessage(), e);
        return body(HttpStatus.CONFLICT, "TRY_AGAIN", "요청이 겹쳤습니다. 다시 시도해 주세요");
    }

    /** 상태와 {code, message} 본문으로 응답을 만든다 */
    private static ResponseEntity<Map<String, String>> body(HttpStatus s, String code, String msg) {
        return ResponseEntity.status(s).body(Map.of("code", code, "message", msg));
    }
}
