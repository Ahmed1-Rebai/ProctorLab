package com.proctorlab.platform.environment;

import java.sql.Timestamp;
import java.time.Clock;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.BuildLog;
import com.proctorlab.contracts.EnvironmentBuilt;
import com.proctorlab.contracts.Messaging;

/** What the Runner Node reports about builds. Serves every institution, so it filters on the one in the message. */
@Component
@RabbitListener(queues = Messaging.API_EVENTS_QUEUE)
class RunnerEvents {

	/** A build's log keeps its last 256 KiB. */
	private static final int LOG_LIMIT = 256 * 1024;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	RunnerEvents(JdbcClient jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	@RabbitHandler
	@Transactional
	void on(BuildLog log) {
		jdbc.sql("""
				update environment_builds
				set log = right(log || :text, :limit), status = case when status = 'QUEUED' then 'RUNNING' else status end
				where id = :id and institution_id = :institution
				""")
			.param("text", String.join("\n", log.lines()) + "\n")
			.param("limit", LOG_LIMIT)
			.param("id", log.buildId())
			.param("institution", log.institutionId())
			.update();
	}

	@RabbitHandler
	@Transactional
	void on(EnvironmentBuilt built) {
		jdbc.sql("""
				update environment_builds
				set status = :status, image = :image, digest = :digest, checks = cast(:checks as jsonb), error = :error, finished_at = :now
				where id = :id and institution_id = :institution and status in ('QUEUED', 'RUNNING')
				""")
			.param("status", built.succeeded() ? "SUCCEEDED" : "FAILED")
			.param("image", built.image())
			.param("digest", built.digest())
			.param("checks", json.writeValueAsString(built.checks() == null ? java.util.List.of() : built.checks()))
			.param("error", built.error())
			.param("now", Timestamp.from(clock.instant()))
			.param("id", built.buildId())
			.param("institution", built.institutionId())
			.update();
	}

}
