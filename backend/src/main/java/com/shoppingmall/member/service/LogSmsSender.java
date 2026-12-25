package com.shoppingmall.member.service;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** 개발용 가짜 문자. 본문은 로컬 디버거로만 확인한다. */
@Slf4j
@Component
public class LogSmsSender implements SmsSender {
    /** 문자를 실제로 보내지 않고, 보낸 것처럼 로그만 남긴다(번호·본문은 남기지 않음) */
    @Override
    public void send(String phone, String text) {
        log.info("[가짜 문자] 발송 모의 처리 · 수신자와 본문 생략");
    }
}
