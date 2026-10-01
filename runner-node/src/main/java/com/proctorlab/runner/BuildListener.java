package com.proctorlab.runner;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.Messaging;

/** Takes build commands from RabbitMQ, one at a time (a build uses the whole machine). */
@Component
class BuildListener {

	private final EnvironmentBuilder builder;

	BuildListener(EnvironmentBuilder builder) {
		this.builder = builder;
	}

	@RabbitListener(queues = Messaging.COMMANDS_QUEUE, concurrency = "1")
	void on(BuildEnvironment command) {
		builder.build(command);
	}

}
