package com.proctorlab.platform.workspace;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunFinished;
import com.proctorlab.contracts.RunStarted;
import com.proctorlab.contracts.WorkspaceFailed;
import com.proctorlab.contracts.WorkspaceFrozen;
import com.proctorlab.contracts.WorkspaceReady;
import com.proctorlab.contracts.WorkspaceSnapshotted;

/**
 * What the Runner Node reports about workspaces and runs. It serves every institution, so it
 * filters on the one in each message. Updates only move a row forward, so a message delivered twice
 * changes nothing the second time.
 */
@Component
@RabbitListener(queues = Messaging.API_WORKSPACE_EVENTS_QUEUE)
class WorkspaceEvents {

	/** Freezing is tried this many times before the workspace is marked failed. */
	static final int FREEZE_ATTEMPTS = 5;

	private static final Logger log = LoggerFactory.getLogger(WorkspaceEvents.class);

	private final JdbcClient jdbc;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	WorkspaceEvents(JdbcClient jdbc, Clock clock, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.events = events;
	}

	@RabbitHandler
	@Transactional
	void on(WorkspaceReady ready) {
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				update workspaces set status = case when attempt_id is null then 'WARM' else 'READY' end, ready_at = :now
				where id = :id and institution_id = :institution and status = 'PROVISIONING'
				""")
			.param("now", now).param("id", ready.workspaceId()).param("institution", ready.institutionId()).update();
	}

	@RabbitHandler
	@Transactional
	void on(WorkspaceSnapshotted snapshot) {
		jdbc.sql("""
				update workspaces set snapshot_key = :key, snapshot_bytes = :bytes, snapshot_at = :now
				where id = :id and institution_id = :institution and status in ('READY', 'FREEZING')
				""")
			.param("key", snapshot.key()).param("bytes", snapshot.bytes()).param("now", Timestamp.from(clock.instant()))
			.param("id", snapshot.workspaceId()).param("institution", snapshot.institutionId()).update();
	}

	@RabbitHandler
	@Transactional
	void on(WorkspaceFrozen frozen) {
		Timestamp now = Timestamp.from(clock.instant());
		int updated = jdbc.sql("""
				update workspaces set status = 'FROZEN', frozen_at = :now, error = null,
				       snapshot_key = coalesce(:key, snapshot_key), snapshot_bytes = coalesce(:bytes, snapshot_bytes),
				       snapshot_at = case when :key is null then snapshot_at else :now end
				where id = :id and institution_id = :institution and status = 'FREEZING'
				""")
			.param("now", now).param("key", frozen.key()).param("bytes", frozen.key() == null ? null : frozen.bytes())
			.param("id", frozen.workspaceId()).param("institution", frozen.institutionId()).update();
		// Their work is archived: it can be graded (the grading module listens).
		if (updated > 0 && frozen.key() != null) {
			jdbc.sql("select attempt_id from workspaces where id = :id").param("id", frozen.workspaceId())
				.query(java.util.UUID.class).optional()
				.ifPresent(attemptId -> events.publishEvent(new WorkspaceArchived(frozen.workspaceId(), attemptId, frozen.institutionId(), frozen.key())));
		}
	}

	@RabbitHandler
	@Transactional
	void on(WorkspaceFailed failed) {
		log.warn("Workspace {}: {} failed: {}", failed.workspaceId(), failed.command(), failed.error());
		switch (failed.command()) {
			case "provision" -> jdbc.sql("""
					update workspaces set status = 'FAILED', error = :error
					where id = :id and institution_id = :institution and status = 'PROVISIONING'
					""")
				.param("error", failed.error()).param("id", failed.workspaceId()).param("institution", failed.institutionId()).update();
			// The container stays paused and nothing is lost: it goes back to READY, and the job freezes it again.
			case "freeze" -> jdbc.sql("""
					update workspaces set status = case when freeze_attempts >= :max then 'FAILED' else 'READY' end, error = :error
					where id = :id and institution_id = :institution and status = 'FREEZING'
					""")
				.param("max", FREEZE_ATTEMPTS).param("error", failed.error()).param("id", failed.workspaceId())
				.param("institution", failed.institutionId()).update();
			// An autosave that failed is simply tried again at the next interval.
			default -> {
			}
		}
	}

	@RabbitHandler
	@Transactional
	void on(RunStarted started) {
		jdbc.sql("""
				update workspace_runs set status = 'RUNNING', started_at = :at
				where id = :id and institution_id = :institution and status = 'QUEUED'
				""")
			.param("at", Timestamp.from(started.startedAt())).param("id", started.runId()).param("institution", started.institutionId()).update();
	}

	@RabbitHandler
	@Transactional
	void on(RunFinished finished) {
		Instant at = finished.finishedAt() == null ? clock.instant() : finished.finishedAt();
		jdbc.sql("""
				update workspace_runs set status = :status, exit_code = :exit, output = :output, truncated = :truncated,
				       error = :error, finished_at = :at, started_at = coalesce(started_at, :at)
				where id = :id and institution_id = :institution and status in ('QUEUED', 'RUNNING')
				""")
			.param("status", finished.outcome().name()).param("exit", finished.exitCode()).param("output", finished.output() == null ? "" : finished.output())
			.param("truncated", finished.truncated()).param("error", finished.error()).param("at", Timestamp.from(at))
			.param("id", finished.runId()).param("institution", finished.institutionId()).update();
	}

}
