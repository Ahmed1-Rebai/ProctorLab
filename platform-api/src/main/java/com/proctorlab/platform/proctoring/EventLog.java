package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.proctoring.ProctoringApi.EventView;

/** Stores and reads proctoring events. Also used by the heartbeat watch, which serves every institution. */
@Component
class EventLog {

	private static final TypeReference<Map<String, Object>> DATA = new TypeReference<>() {
	};

	private final JdbcClient jdbc;

	private final JsonMapper json;

	EventLog(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	void record(UUID attemptId, String institutionId, ProctoringEventType type, EventSource source, Instant occurredAt,
			Instant receivedAt, @Nullable Long batchSeq, Map<String, ?> data) {
		jdbc.sql("""
				insert into proctoring_events (id, institution_id, attempt_id, type, severity, source, occurred_at, received_at, batch_seq, data)
				values (:id, :institution, :attempt, :type, :severity, :source, :occurred, :received, :seq, cast(:data as jsonb))
				""")
			.param("id", UUID.randomUUID())
			.param("institution", institutionId)
			.param("attempt", attemptId)
			.param("type", type.name())
			.param("severity", type.severity().name())
			.param("source", source.name())
			.param("occurred", Timestamp.from(occurredAt))
			.param("received", Timestamp.from(receivedAt))
			.param("seq", batchSeq)
			.param("data", json.writeValueAsString(data))
			.update();
	}

	/** An attempt's events in the order they happened. */
	List<EventView> forAttempt(UUID attemptId, String institutionId) {
		return jdbc.sql("""
				select id, type, severity, source, occurred_at, received_at, batch_seq, data::text as data
				from proctoring_events
				where attempt_id = :attempt and institution_id = :institution
				order by occurred_at, received_at
				""")
			.param("attempt", attemptId)
			.param("institution", institutionId)
			.query((rs, n) -> new EventView(rs.getObject("id", UUID.class),
					ProctoringEventType.valueOf(rs.getString("type")), Severity.valueOf(rs.getString("severity")),
					EventSource.valueOf(rs.getString("source")), rs.getTimestamp("occurred_at").toInstant(),
					rs.getTimestamp("received_at").toInstant(), rs.getObject("batch_seq", Long.class),
					json.readValue(rs.getString("data"), DATA)))
			.list();
	}

}
