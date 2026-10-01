package com.proctorlab.platform.grading;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.grading.GradingApi.GradingKind;
import com.proctorlab.platform.grading.GradingApi.GradingStatus;
import com.proctorlab.platform.grading.GradingApi.GradingView;
import com.proctorlab.platform.grading.GradingApi.TestStatus;
import com.proctorlab.platform.grading.GradingApi.TestView;

/**
 * The gradings and their test results. Grading also runs in the background, with no signed-in user,
 * so every query names the institution (or an id that belongs to one).
 */
@Component
class GradingStore {

	/** The columns of a grading, without its tests. */
	record Row(UUID id, String institutionId, GradingKind kind, @Nullable UUID examId, UUID itemId, @Nullable UUID attemptId,
			String fingerprint, GradingStatus status, @Nullable Integer passed, @Nullable Integer total, @Nullable BigDecimal points,
			@Nullable BigDecimal maxPoints, @Nullable String error, String log, Instant queuedAt, @Nullable Instant finishedAt) {
	}

	private static final String COLUMNS = """
			select id, institution_id, kind, exam_id, item_id, attempt_id, fingerprint, status, passed, total, points, max_points,
			       error, log, queued_at, finished_at
			from gradings
			""";

	private final JdbcClient jdbc;

	GradingStore(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	UUID queue(GradingKind kind, String institution, @Nullable UUID examId, UUID itemId, @Nullable UUID attemptId, String fingerprint,
			@Nullable String archiveKey, BigDecimal maxPoints, @Nullable String requestedBy, Instant now) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into gradings (id, institution_id, kind, exam_id, item_id, attempt_id, fingerprint, archive_key, status, max_points,
				                      queued_at, requested_by)
				values (:id, :institution, :kind, :exam, :item, :attempt, :fingerprint, :archive, 'QUEUED', :max, :now, :by)
				""")
			.param("id", id).param("institution", institution).param("kind", kind.name()).param("exam", examId).param("item", itemId)
			.param("attempt", attemptId).param("fingerprint", fingerprint).param("archive", archiveKey).param("max", maxPoints)
			.param("now", Timestamp.from(now)).param("by", requestedBy).update();
		return id;
	}

	Optional<Row> find(UUID id) {
		return jdbc.sql(COLUMNS + " where id = :id").param("id", id).query((rs, n) -> row(rs)).optional();
	}

	/** The newest grading of the candidate's work on the task. */
	Optional<Row> latestForAttempt(UUID attemptId, UUID itemId) {
		return jdbc.sql(COLUMNS + " where attempt_id = :attempt and item_id = :item and kind = 'ATTEMPT' order by seq desc limit 1")
			.param("attempt", attemptId).param("item", itemId).query((rs, n) -> row(rs)).optional();
	}

	/** The newest grading of each of the attempts (the one task of their exam). */
	java.util.Map<UUID, Row> latestForAttempts(java.util.Collection<UUID> attemptIds) {
		if (attemptIds.isEmpty()) {
			return java.util.Map.of();
		}
		java.util.Map<UUID, Row> latest = new java.util.HashMap<>();
		jdbc.sql(COLUMNS.replace("select id,", "select distinct on (attempt_id) id,") + " where attempt_id in (:ids) and kind = 'ATTEMPT' order by attempt_id, seq desc")
			.param("ids", attemptIds).query((rs, n) -> row(rs)).list().forEach(row -> latest.put(row.attemptId(), row));
		return latest;
	}

	Optional<Row> latestReference(UUID itemId, String institution) {
		return jdbc.sql(COLUMNS + " where item_id = :item and institution_id = :institution and kind = 'REFERENCE' order by seq desc limit 1")
			.param("item", itemId).param("institution", institution).query((rs, n) -> row(rs)).optional();
	}

	/** Gradings of the same work that were asked for after this one. */
	boolean supersededByNewer(Row grading) {
		return jdbc.sql("""
				select count(*) from gradings
				where attempt_id = :attempt and item_id = :item and kind = 'ATTEMPT' and seq > (select seq from gradings where id = :id)
				""")
			.param("attempt", grading.attemptId()).param("item", grading.itemId()).param("id", grading.id())
			.query(Integer.class).single() > 0;
	}

	/** Records the outcome, once: a grading that is not queued any more is left as it is. Returns whether it was recorded. */
	boolean complete(UUID id, GradingStatus status, @Nullable Integer passed, @Nullable Integer total, @Nullable BigDecimal points,
			@Nullable String error, String log, Instant finishedAt, List<TestView> tests) {
		int updated = jdbc.sql("""
				update gradings set status = :status, passed = :passed, total = :total, points = :points, error = :error, log = :log,
				                    finished_at = :at
				where id = :id and status = 'QUEUED'
				""")
			.param("status", status.name()).param("passed", passed).param("total", total).param("points", points).param("error", error)
			.param("log", log).param("at", Timestamp.from(finishedAt)).param("id", id).update();
		if (updated == 0) {
			return false;
		}
		int position = 0;
		for (TestView test : tests) {
			jdbc.sql("""
					insert into grading_results (grading_id, position, name, suite, status, message, seconds)
					values (:grading, :position, :name, :suite, :status, :message, :seconds)
					""")
				.param("grading", id).param("position", position++).param("name", test.name()).param("suite", test.suite())
				.param("status", test.status().name()).param("message", test.message()).param("seconds", test.seconds()).update();
		}
		return true;
	}

	List<TestView> tests(UUID gradingId) {
		return jdbc.sql("select name, suite, status, message, seconds from grading_results where grading_id = :id order by position")
			.param("id", gradingId)
			.query((rs, n) -> new TestView(rs.getString("name"), rs.getString("suite"), TestStatus.valueOf(rs.getString("status")),
					rs.getString("message"), rs.getObject("seconds") == null ? null : rs.getDouble("seconds")))
			.list();
	}

	GradingView view(Row row) {
		return new GradingView(row.id(), row.kind(), row.status(), row.passed(), row.total(), row.points(), row.maxPoints(), row.error(), row.log(),
				row.queuedAt(), row.finishedAt(), tests(row.id()));
	}

	/** The queue's oldest waiting gradings: a runner that never answers must not leave them waiting for ever. */
	List<UUID> queuedBefore(Instant before) {
		return jdbc.sql("select id from gradings where status = 'QUEUED' and queued_at <= :before")
			.param("before", Timestamp.from(before)).query(UUID.class).list();
	}

	private static Row row(ResultSet rs) throws SQLException {
		return new Row(rs.getObject("id", UUID.class), rs.getString("institution_id"), GradingKind.valueOf(rs.getString("kind")),
				rs.getObject("exam_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getObject("attempt_id", UUID.class),
				rs.getString("fingerprint"), GradingStatus.valueOf(rs.getString("status")), (Integer) rs.getObject("passed"), (Integer) rs.getObject("total"),
				rs.getBigDecimal("points"), rs.getBigDecimal("max_points"), rs.getString("error"), rs.getString("log"),
				rs.getTimestamp("queued_at").toInstant(), rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant());
	}

}
