package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.proctoring.ProctoringApi.EventView;
import com.proctorlab.platform.storage.ObjectStorage;

/** Stores and reads proctoring events. Also used by the heartbeat watch, which serves every institution. */
@Component
class EventLog {

	private static final TypeReference<Map<String, Object>> DATA = new TypeReference<>() {
	};

	/** How long the link to an evidence photo works. */
	private static final Duration VIEW_LIFETIME = Duration.ofMinutes(10);

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ObjectStorage storage;

	private final ApplicationEventPublisher publisher;

	private final MeterRegistry meters;

	EventLog(JdbcClient jdbc, JsonMapper json, ObjectStorage storage, ApplicationEventPublisher publisher, MeterRegistry meters) {
		this.jdbc = jdbc;
		this.json = json;
		this.storage = storage;
		this.publisher = publisher;
		this.meters = meters;
	}

	void record(UUID attemptId, String institutionId, ProctoringEventType type, EventSource source, Instant occurredAt,
			Instant receivedAt, @Nullable Long batchSeq, Map<String, ?> data) {
		record(attemptId, institutionId, type, source, occurredAt, receivedAt, batchSeq, data, null);
	}

	void record(UUID attemptId, String institutionId, ProctoringEventType type, EventSource source, Instant occurredAt,
			Instant receivedAt, @Nullable Long batchSeq, Map<String, ?> data, @Nullable UUID evidenceId) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into proctoring_events (id, institution_id, attempt_id, type, severity, source, occurred_at, received_at, batch_seq, data, evidence_id)
				values (:id, :institution, :attempt, :type, :severity, :source, :occurred, :received, :seq, cast(:data as jsonb), :evidence)
				""")
			.param("id", id)
			.param("institution", institutionId)
			.param("attempt", attemptId)
			.param("type", type.name())
			.param("severity", type.severity().name())
			.param("source", source.name())
			.param("occurred", Timestamp.from(occurredAt))
			.param("received", Timestamp.from(receivedAt))
			.param("seq", batchSeq)
			.param("data", json.writeValueAsString(data))
			.param("evidence", evidenceId)
			.update();
		meters.counter("proctorlab.events", "type", type.name(), "severity", type.severity().name(), "source", source.name()).increment();
		publisher.publishEvent(new EventRecorded(id, attemptId, institutionId, System.nanoTime()));
	}

	/** An attempt's events in the order they happened. */
	List<EventView> forAttempt(UUID attemptId, String institutionId) {
		return jdbc.sql("""
				select e.id, e.type, e.severity, e.source, e.occurred_at, e.received_at, e.batch_seq, e.data::text as data,
				       e.evidence_id, v.object_key, e.review_status, e.review_note
				from proctoring_events e left join evidence v on v.id = e.evidence_id
				where e.attempt_id = :attempt and e.institution_id = :institution
				order by e.occurred_at, e.received_at
				""")
			.param("attempt", attemptId)
			.param("institution", institutionId)
			.query((rs, n) -> new EventView(rs.getObject("id", UUID.class),
					ProctoringEventType.valueOf(rs.getString("type")), Severity.valueOf(rs.getString("severity")),
					EventSource.valueOf(rs.getString("source")), rs.getTimestamp("occurred_at").toInstant(),
					rs.getTimestamp("received_at").toInstant(), rs.getObject("batch_seq", Long.class),
					json.readValue(rs.getString("data"), DATA), rs.getObject("evidence_id", UUID.class),
					rs.getString("object_key") == null ? null : storage.presignDownload(rs.getString("object_key"), VIEW_LIFETIME),
					MonitorApi.ReviewStatus.valueOf(rs.getString("review_status")), rs.getString("review_note")))
			.list();
	}

}
