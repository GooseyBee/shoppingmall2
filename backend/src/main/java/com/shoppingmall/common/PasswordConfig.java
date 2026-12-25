package com.shoppingmall.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 비밀번호 해시 도구(PasswordEncoder)를 만드는 설정 */
@Configuration
public class PasswordConfig {

    /** 비밀번호는 BCrypt 해시로만 저장한다(원문 저장 안 함) */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
