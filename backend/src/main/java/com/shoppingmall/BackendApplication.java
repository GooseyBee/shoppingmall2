package com.shoppingmall;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 스프링 부트 앱의 시작점. 쇼핑몰 백엔드 서버 전체를 띄운다. */
@SpringBootApplication
@EnableScheduling   // 정해진 시각에 도는 작업(탈퇴 해시 정리, 판매 상태 자동 전환 등)
public class BackendApplication {

	/** 프로그램 시작 메서드. 기본 시간대를 한국 시간으로 맞춘 뒤 스프링 앱을 실행한다. */
	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));   // DB 일시는 한국 시간
		SpringApplication.run(BackendApplication.class, args);
	}

}
