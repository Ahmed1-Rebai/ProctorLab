package com.proctorlab.platform.attempt;

import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.common.StatusGauges;

/** What Prometheus reads about attempts: how many candidates are checking in, working, or done. */
@Component
class AttemptMetrics {

	AttemptMetrics(MeterRegistry registry, JdbcClient jdbc) {
		StatusGauges.register(registry, "proctorlab.attempts", "Attempts by status", jdbc,
				"select status, count(*) from attempts group by status", List.of("CHECKING_IN", "IN_PROGRESS", "SUBMITTED", "TERMINATED"));
	}

}
