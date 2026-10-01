package com.proctorlab.runner;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// No broker in unit tests: the listeners do not start.
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
class RunnerNodeApplicationTests {

	@Test
	void contextLoads() {
	}

}
