package com.proctorlab.platform.proctoring;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.proctoring.*}: the secret batch keys are derived from, how often the Secure
 * Client checks the computer and sends a heartbeat, and how long a silence the server tolerates.
 */
@ConfigurationProperties("proctorlab.proctoring")
public record ProctoringProperties(String eventSecret, Duration checkInterval, Duration heartbeatInterval,
		Duration heartbeatTimeout) {

	public ProctoringProperties {
		checkInterval = checkInterval == null ? Duration.ofSeconds(3) : checkInterval;
		heartbeatInterval = heartbeatInterval == null ? Duration.ofSeconds(10) : heartbeatInterval;
		heartbeatTimeout = heartbeatTimeout == null ? Duration.ofSeconds(30) : heartbeatTimeout;
		if (heartbeatTimeout.compareTo(heartbeatInterval.multipliedBy(2)) < 0) {
			throw new IllegalArgumentException("proctorlab.proctoring.heartbeat-timeout must allow at least two missed heartbeats");
		}
	}

}
