package com.example.taxisharing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TaxisharingApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaxisharingApplication.class, args);
	}

}
