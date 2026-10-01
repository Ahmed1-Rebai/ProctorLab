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

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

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

	/** Reports workspaces whose containers were lost, so that the API can start them again from their autosave. */
	@Bean(destroyMethod = "close")
	WorkspaceWatcher workspaceWatcher(DockerClient docker, DockerWorkspaces workspaces, org.springframework.amqp.rabbit.core.RabbitTemplate rabbit) {
		return new WorkspaceWatcher(docker, workspaces, lost -> rabbit.convertAndSend(Messaging.EVENTS, lost.route(), lost)).start();
	}

	/** Messages are JSON; only the shared contract classes are read from them. */
	@Bean
	MessageConverter messageConverter(JsonMapper json) {
		return new JacksonJsonMessageConverter(json, Messaging.TRUSTED_PACKAGE);
	}

	/** The object storage, for workspace archives. */
	@Bean(destroyMethod = "close")
	S3Client s3Client(RunnerProperties properties) {
		RunnerProperties.Storage storage = properties.storage();
		return S3Client.builder()
			.endpointOverride(storage.endpoint())
			.region(Region.of(storage.region()))
			.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(storage.accessKey(), storage.secretKey())))
			.forcePathStyle(true)
			.build();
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

	/** Builds: one at a time. A command that keeps failing is moved to the dead-letter queue, for someone to look at. */
	@Bean
	Queue commandsQueue() {
		return queue(Messaging.COMMANDS_QUEUE, Messaging.BUILD);
	}

	/** Provisioning, snapshots and freezing of workspaces: quick, so not stuck behind a build. */
	@Bean
	Queue workspacesQueue() {
		return queue(Messaging.WORKSPACES_QUEUE, Messaging.WORKSPACE);
	}

	/** Runs wait here until a slot of the pool is free. */
	@Bean
	Queue runsQueue() {
		return queue(Messaging.RUNS_QUEUE, Messaging.RUN);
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
	Binding workspacesBinding() {
		return BindingBuilder.bind(workspacesQueue()).to(commands()).with(Messaging.WORKSPACE);
	}

	@Bean
	Binding runsBinding() {
		return BindingBuilder.bind(runsQueue()).to(commands()).with(Messaging.RUN);
	}

	@Bean
	Binding deadBuildsBinding() {
		return BindingBuilder.bind(deadLettersQueue()).to(deadLetters()).with(Messaging.BUILD);
	}

	@Bean
	Binding deadWorkspacesBinding() {
		return BindingBuilder.bind(deadLettersQueue()).to(deadLetters()).with(Messaging.WORKSPACE);
	}

	@Bean
	Binding deadRunsBinding() {
		return BindingBuilder.bind(deadLettersQueue()).to(deadLetters()).with(Messaging.RUN);
	}

	private static Queue queue(String name, String key) {
		return QueueBuilder.durable(name)
			.withArguments(Map.of("x-dead-letter-exchange", Messaging.DEAD_LETTERS, "x-dead-letter-routing-key", key))
			.build();
	}

}
