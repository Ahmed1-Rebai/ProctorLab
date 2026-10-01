package com.proctorlab.platform.common;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.amqp.autoconfigure.RabbitTemplateConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunnerCommand;

/**
 * RabbitMQ between the API and the Runner Node (builds, workspaces and runs). Commands for the runner are published as events
 * and externalized by Spring Modulith: stored with the transaction (the outbox), sent after it
 * commits, and sent again after a restart if that failed.
 */
@Configuration
class RunnerMessaging {

	@Bean
	EventExternalizationConfiguration runnerCommands() {
		return EventExternalizationConfiguration.externalizing()
			.select(event -> event instanceof RunnerCommand)
			.routeAll(event -> RoutingTarget.forTarget(Messaging.COMMANDS).andKey(((RunnerCommand) event).route()))
			.build();
	}

	/** Messages are JSON; only the shared contract classes are read from them. */
	@Bean
	MessageConverter messageConverter(JsonMapper json) {
		return new JacksonJsonMessageConverter(json, Messaging.TRUSTED_PACKAGE);
	}

	/**
	 * The template, configured by Spring Boot, with the converter above. (Spring Modulith would
	 * otherwise set its own JSON converter on Boot's template, one that trusts no application class.)
	 */
	@Bean
	RabbitTemplate rabbitTemplate(RabbitTemplateConfigurer configurer, ConnectionFactory connectionFactory, MessageConverter messageConverter) {
		RabbitTemplate template = new RabbitTemplate();
		configurer.configure(template, connectionFactory);
		template.setMessageConverter(messageConverter);
		return template;
	}

	@Bean
	DirectExchange runnerCommandsExchange() {
		return new DirectExchange(Messaging.COMMANDS);
	}

	@Bean
	DirectExchange runnerEventsExchange() {
		return new DirectExchange(Messaging.EVENTS);
	}

	@Bean
	Queue runnerEventsQueue() {
		return QueueBuilder.durable(Messaging.API_EVENTS_QUEUE).build();
	}

	@Bean
	Binding runnerEventsBinding() {
		return BindingBuilder.bind(runnerEventsQueue()).to(runnerEventsExchange()).with(Messaging.BUILD);
	}

}
