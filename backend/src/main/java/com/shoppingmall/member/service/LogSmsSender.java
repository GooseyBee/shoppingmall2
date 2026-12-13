package com.shoppingmall.member.service;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** 가짜 문자: 실제로 보내지 않고 서버 로그에 찍는다(개발용). 로그에서 인증번호를 보고 입력하면 된다 */
@Slf4j
@Component
public class LogSmsSender implements SmsSender {
    @Override
    public void send(String phone, String text) {
        log.info("[가짜 문자] {} ← {}", phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4), text);
    }
}
