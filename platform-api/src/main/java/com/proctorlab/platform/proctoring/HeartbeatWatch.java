package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records HEARTBEAT_MISSED when a Secure Client exam has been silent for longer than the timeout:
 * the client was closed, crashed, lost its network, or was stopped on purpose. Runs for every
 * institution at once, so it reads the attempts table directly instead of through the attempt module.
 */
@Component
class HeartbeatWatch {

	private record Silent(UUID attemptId, String institutionId, Instant lastSeenAt) {
	}

	private final JdbcClient jdbc;

	private final EventLog events;

	private final Clock clock;

	private final Duration timeout;

	HeartbeatWatch(JdbcClient jdbc, EventLog events, Clock clock, ProctoringProperties properties) {
		this.jdbc = jdbc;
		this.events = events;
		this.clock = clock;
		this.timeout = properties.heartbeatTimeout();
	}

	@Scheduled(fixedDelayString = "${proctorlab.proctoring.heartbeat-watch-interval:5s}")
	@Transactional
	public void check() {
		Instant now = clock.instant();
		Timestamp silentBefore = Timestamp.from(now.minus(timeout));
		List<Silent> silent = new ArrayList<>();
		// Started in the Secure Client but monitoring never began: silent since the start.
		silent.addAll(jdbc.sql("""
				insert into attempt_monitors (attempt_id, institution_id, epoch, last_seq, last_seen_at, missed_since)
				select a.id, a.institution_id, 0, 0, a.created_at, :now
				from attempts a
				where a.client = 'SECURE_CLIENT' and a.status in ('CHECKING_IN', 'IN_PROGRESS') and (a.deadline is null or a.deadline > :now)
				  and a.created_at < :silentBefore
				  and not exists (select 1 from attempt_monitors m where m.attempt_id = a.id)
				on conflict (attempt_id) do nothing
				returning attempt_id, institution_id, last_seen_at
				""")
			.param("now", Timestamp.from(now))
			.param("silentBefore", silentBefore)
			.query(this::silent)
			.list());
		// Monitored, but no batch since the timeout. Setting missed_since records each silence once.
		silent.addAll(jdbc.sql("""
				update attempt_monitors m set missed_since = :now
				from attempts a
				where a.id = m.attempt_id and a.status in ('CHECKING_IN', 'IN_PROGRESS') and (a.deadline is null or a.deadline > :now)
				  and m.missed_since is null and m.last_seen_at < :silentBefore
				returning m.attempt_id, m.institution_id, m.last_seen_at
				""")
			.param("now", Timestamp.from(now))
			.param("silentBefore", silentBefore)
			.query(this::silent)
			.list());
		for (Silent attempt : silent) {
			events.record(attempt.attemptId(), attempt.institutionId(), ProctoringEventType.HEARTBEAT_MISSED, EventSource.SERVER,
					attempt.lastSeenAt().plus(timeout), now, null, Map.of("lastSeenAt", attempt.lastSeenAt().toString()));
		}
	}

	private Silent silent(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new Silent(rs.getObject("attempt_id", UUID.class), rs.getString("institution_id"),
				rs.getTimestamp("last_seen_at").toInstant());
	}

}
