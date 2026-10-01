package com.proctorlab.platform.workspace;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Binding.DestinationType;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.proctorlab.contracts.Messaging;

@Configuration
@EnableConfigurationProperties(WorkspaceProperties.class)
class WorkspaceConfig {

	/** What the runner reports about workspaces and runs (builds have their own queue). */
	@Bean
	Queue workspaceEventsQueue() {
		return QueueBuilder.durable(Messaging.API_WORKSPACE_EVENTS_QUEUE).build();
	}

	@Bean
	Binding workspaceEventsBinding() {
		return new Binding(Messaging.API_WORKSPACE_EVENTS_QUEUE, DestinationType.QUEUE, Messaging.EVENTS, Messaging.WORKSPACE, null);
	}

	@Bean
	Binding runEventsBinding() {
		return new Binding(Messaging.API_WORKSPACE_EVENTS_QUEUE, DestinationType.QUEUE, Messaging.EVENTS, Messaging.RUN, null);
	}

	/** Runs the background jobs (autosave, freeze, pre-warm); tests turn them off and call them with a clock they control. */
	@Configuration
	@EnableScheduling
	@ConditionalOnProperty(name = "proctorlab.workspaces.jobs", havingValue = "true", matchIfMissing = true)
	static class Scheduling {
	}

}
