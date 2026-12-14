package com.example.taxisharing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
// @Scheduled가 붙은 메서드(RideQueueService.expireOldRequests)를 Spring이 주기적으로 실행하게 켭니다.
// 이 줄이 없으면 @Scheduled는 무시되어 오래된 대기 요청이 만료되지 않습니다.
@EnableScheduling
public class TaxisharingApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaxisharingApplication.class, args);
	}

}
