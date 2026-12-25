package com.shoppingmall.member.service;

/** 문자 보내기. 지금은 가짜(LogSmsSender)이고, 문자 회사를 붙일 때 이 인터페이스의 구현만 바꾼다 */
public interface SmsSender {
    /** phone 번호로 text 문자를 보낸다 */
    void send(String phone, String text);
}
