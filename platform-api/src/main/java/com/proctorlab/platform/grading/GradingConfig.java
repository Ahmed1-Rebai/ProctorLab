package com.proctorlab.platform.grading;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Binding.DestinationType;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.proctorlab.contracts.Messaging;

@Configuration
@EnableConfigurationProperties(GradingProperties.class)
class GradingConfig {

	/** What the runner reports about grading. */
	@Bean
	Queue gradingEventsQueue() {
		return QueueBuilder.durable(Messaging.API_GRADING_EVENTS_QUEUE).build();
	}

	@Bean
	Binding gradingEventsBinding() {
		return new Binding(Messaging.API_GRADING_EVENTS_QUEUE, DestinationType.QUEUE, Messaging.EVENTS, Messaging.GRADE, null);
	}

}
