package com.proctorlab.platform.workspace;

import java.util.List;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.common.StatusGauges;

/** What Prometheus reads about workspaces and the runs waiting for the shared pool. */
@Component
class WorkspaceMetrics {

	WorkspaceMetrics(MeterRegistry registry, JdbcClient jdbc, WorkspaceProperties properties) {
		StatusGauges.register(registry, "proctorlab.workspaces", "Workspaces by status", jdbc,
				"select status, count(*) from workspaces group by status",
				List.of("PROVISIONING", "WARM", "READY", "FREEZING", "FROZEN", "FAILED", "REMOVED"));
		StatusGauges.register(registry, "proctorlab.runs.open", "Runs waiting for a slot of the pool (QUEUED) or running in it (RUNNING)", jdbc,
				"select status, count(*) from workspace_runs where status in ('QUEUED', 'RUNNING') group by status", List.of("QUEUED", "RUNNING"));
		Gauge.builder("proctorlab.workspaces.capacity", properties, WorkspaceProperties::capacity)
			.description("How many workspaces may exist at once").register(registry);
	}

}
