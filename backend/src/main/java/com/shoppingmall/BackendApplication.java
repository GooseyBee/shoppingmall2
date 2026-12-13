package com.shoppingmall;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling   // 정해진 시각에 도는 작업(탈퇴 해시 정리, 판매 상태 자동 전환 등)
public class BackendApplication {

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));   // DB 일시는 한국 시간
		SpringApplication.run(BackendApplication.class, args);
	}

}
