package com.proctorlab.platform.grading;

import java.util.List;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.common.StatusGauges;

/** What Prometheus reads about grading. */
@Component
class GradingMetrics {

	GradingMetrics(MeterRegistry registry, JdbcClient jdbc) {
		StatusGauges.register(registry, "proctorlab.gradings", "Gradings by status", jdbc,
				"select status, count(*) from gradings group by status", List.of("QUEUED", "GRADED", "ERROR"));
	}

}
