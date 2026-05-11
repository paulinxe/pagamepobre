package com.pagamepobre.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PagamepobreApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(PagamepobreApiApplication.class, args);
	}

}
