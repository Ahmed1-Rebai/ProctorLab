package com.proctorlab.platform.grading;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code proctorlab.grading.*}: how long a grading may run, and how long one may wait in the queue. */
@ConfigurationProperties("proctorlab.grading")
public record GradingProperties(Duration timeout, Duration queueAllowance) {

	public GradingProperties {
		timeout = timeout == null ? Duration.ofSeconds(180) : timeout;
		queueAllowance = queueAllowance == null ? Duration.ofMinutes(15) : queueAllowance;
	}

}
