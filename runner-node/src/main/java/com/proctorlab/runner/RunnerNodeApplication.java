package com.proctorlab.runner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RunnerNodeApplication {

	public static void main(String[] args) {
		SpringApplication.run(RunnerNodeApplication.class, args);
	}

}
