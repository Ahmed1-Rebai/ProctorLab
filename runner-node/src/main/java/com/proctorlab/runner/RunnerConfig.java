package com.proctorlab.runner;

import java.time.Duration;
import java.util.Map;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.Messaging;

@Configuration
@EnableConfigurationProperties(RunnerProperties.class)
class RunnerConfig {

	/** The Docker Engine: this runner is the only component that has access to it. */
	@Bean(destroyMethod = "close")
	DockerClient dockerClient(RunnerProperties properties) {
		DefaultDockerClientConfig config = DefaultDockerClientConfig.createDefaultConfigBuilder()
			.withDockerHost(properties.dockerHost())
			.withApiVersion(properties.dockerApiVersion())
			.build();
		ApacheDockerHttpClient http = new ApacheDockerHttpClient.Builder()
			.dockerHost(config.getDockerHost())
			.connectionTimeout(Duration.ofSeconds(10))
			.responseTimeout(properties.buildTimeout())
			.build();
		return DockerClientImpl.getInstance(config, http);
	}

	/** Messages are JSON; only the shared contract classes are read from them. */
	@Bean
	MessageConverter messageConverter(JsonMapper json) {
		return new JacksonJsonMessageConverter(json, Messaging.TRUSTED_PACKAGE);
	}

	@Bean
	DirectExchange commands() {
		return new DirectExchange(Messaging.COMMANDS);
	}

	@Bean
	DirectExchange deadLetters() {
		return new DirectExchange(Messaging.DEAD_LETTERS);
	}

	@Bean
	DirectExchange events() {
		return new DirectExchange(Messaging.EVENTS);
	}

	/** A command that keeps failing is moved to the dead-letter queue, for someone to look at. */
	@Bean
	Queue commandsQueue() {
		return QueueBuilder.durable(Messaging.COMMANDS_QUEUE)
			.withArguments(Map.of("x-dead-letter-exchange", Messaging.DEAD_LETTERS, "x-dead-letter-routing-key", Messaging.BUILD))
			.build();
	}

	@Bean
	Queue deadLettersQueue() {
		return QueueBuilder.durable(Messaging.DEAD_LETTERS_QUEUE).build();
	}

	@Bean
	Binding commandsBinding() {
		return BindingBuilder.bind(commandsQueue()).to(commands()).with(Messaging.BUILD);
	}

	@Bean
	Binding deadLettersBinding() {
		return BindingBuilder.bind(deadLettersQueue()).to(deadLetters()).with(Messaging.BUILD);
	}

}
