package com.proctorlab.platform.proctoring;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableConfigurationProperties(ProctoringProperties.class)
class ProctoringConfig {

	/** Runs the heartbeat watch; tests turn it off and call it themselves, with a clock they control. */
	@Configuration
	@EnableScheduling
	@ConditionalOnProperty(name = "proctorlab.proctoring.heartbeat-watch", havingValue = "true", matchIfMissing = true)
	static class Scheduling {
	}

}
