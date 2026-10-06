package com.proctorlab.platform.proctoring;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.proctoring.MonitorApi.Alert;
import com.proctorlab.platform.proctoring.MonitorApi.PhoneCheckIn;
import com.proctorlab.platform.proctoring.MonitorApi.ReviewStatus;
import com.proctorlab.platform.proctoring.MonitorApi.Seat;
import com.proctorlab.platform.proctoring.MonitorApi.SeatStatus;
import com.proctorlab.platform.proctoring.RiskEngine.Flag;
import com.proctorlab.platform.proctoring.RiskEngine.Risk;
import com.proctorlab.platform.storage.ObjectStorage;

/**
 * What the dashboard shows, read in a few queries. It also serves updates sent after a commit, when
 * no one is signed in, so it filters on the institution explicitly and reads the attempt and
 * check-in tables directly.
 */
@Component
class MonitorQueries {

	/** A Secure Client silent for longer than this is shown offline (as the heartbeat watch sees it). */
	private static final Duration ONLINE = Duration.ofSeconds(30);

	/** Flags older than this no longer weigh anything (a weight halves every 10 minutes). */
	private static final Duration RISK_WINDOW = Duration.ofHours(2);

	private static final Duration VIEW_LIFETIME = Duration.ofMinutes(10);

	private static final TypeReference<Map<String, Object>> DATA = new TypeReference<>() {
	};

	private record Person(String email, @Nullable String userId, @Nullable String name, @Nullable UUID attemptId,
			@Nullable String status, @Nullable Instant deadline, @Nullable Instant lastSeenAt, @Nullable Instant missedSince,
			@Nullable String checkIn, boolean phonePaired, boolean phoneFinished, int checksDone, int checksFailed) {
	}

	private record Row(UUID id, UUID attemptId, ProctoringEventType type, Severity severity, Instant occurredAt,
			Instant receivedAt, String data, ReviewStatus review, @Nullable String objectKey) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ObjectStorage storage;

	MonitorQueries(JdbcClient jdbc, JsonMapper json, ObjectStorage storage) {
		this.jdbc = jdbc;
		this.json = json;
		this.storage = storage;
	}

	Optional<UUID> sessionOf(UUID attemptId, String institution) {
		return jdbc.sql("select session_id from attempts where id = :attempt and institution_id = :institution")
			.param("attempt", attemptId).param("institution", institution).query(UUID.class).optional();
	}

	/** Every invited candidate, and anyone who started (even if removed from the list since). */
	List<Seat> seats(UUID sessionId, String institution, Instant now) {
		List<Person> people = jdbc.sql("""
				with people as (
				  select sc.email, coalesce(sc.user_id, u.id) as user_id
				  from session_candidates sc
				  left join users u on u.institution_id = sc.institution_id and lower(u.email) = sc.email
				  where sc.session_id = :session and sc.institution_id = :institution
				  union
				  select lower(coalesce(u.email, a.candidate_id)), a.candidate_id
				  from attempts a left join users u on u.id = a.candidate_id
				  where a.session_id = :session and a.institution_id = :institution
				)
				select p.email, p.user_id, u.display_name, a.id as attempt_id, a.status, a.deadline,
				       m.last_seen_at, m.missed_since, c.status as checkin,
				       coalesce(cp.paired, false) as phone_paired, coalesce(cp.finished, false) as phone_finished,
				       coalesce(cc.done, 0) as checks_done, coalesce(cc.failed, 0) as checks_failed
				from people p
				left join users u on u.id = p.user_id
				left join attempts a on a.session_id = :session and a.candidate_id = p.user_id
				left join attempt_monitors m on m.attempt_id = a.id
				left join checkins c on c.attempt_id = a.id
				left join lateral (select bool_or(paired_at is not null) as paired, bool_or(finished_at is not null) as finished
				                   from checkin_pairings where attempt_id = a.id) cp on true
				left join lateral (select count(*) filter (where status <> 'FAILED' and kind <> 'DESK_FACE') as done,
				                          count(*) filter (where status = 'FAILED') as failed
				                   from checkin_checks where attempt_id = a.id) cc on true
				""")
			.param("session", sessionId)
			.param("institution", institution)
			.query(this::person)
			.list();
		List<UUID> attempts = people.stream().map(Person::attemptId).filter(id -> id != null).toList();
		Map<UUID, List<Row>> events = events(attempts, institution, now.minus(RISK_WINDOW)).stream()
			.collect(Collectors.groupingBy(Row::attemptId));
		return people.stream()
			.map(p -> seat(p, events.getOrDefault(p.attemptId(), List.of()), now))
			.sorted(Comparator.comparing((Seat s) -> s.name() == null ? s.email() : s.name(), String.CASE_INSENSITIVE_ORDER))
			.toList();
	}

	Optional<Seat> seat(UUID attemptId, String institution, Instant now) {
		return sessionOf(attemptId, institution)
			.flatMap(session -> seats(session, institution, now).stream().filter(s -> attemptId.equals(s.attemptId())).findFirst());
	}

	/** The latest flags of the session (orange and red ones), newest first. */
	List<Alert> alerts(UUID sessionId, String institution, int limit) {
		List<Row> rows = jdbc.sql(EVENTS + """
				join attempts a on a.id = e.attempt_id
				where a.session_id = :session and e.institution_id = :institution and e.severity in ('MEDIUM', 'HIGH')
				order by e.received_at desc limit :limit
				""")
			.param("session", sessionId).param("institution", institution).param("limit", limit)
			.query(this::row).list();
		return alertsFor(rows, institution);
	}

	List<Alert> alertsByIds(Collection<UUID> eventIds, String institution) {
		if (eventIds.isEmpty()) {
			return List.of();
		}
		List<Row> rows = jdbc.sql(EVENTS + " where e.id in (:ids) and e.institution_id = :institution order by e.received_at")
			.param("ids", eventIds).param("institution", institution).query(this::row).list();
		return alertsFor(rows, institution);
	}

	private List<Row> events(List<UUID> attempts, String institution, Instant since) {
		if (attempts.isEmpty()) {
			return List.of();
		}
		return jdbc.sql(EVENTS + " where e.attempt_id in (:attempts) and e.institution_id = :institution and e.received_at > :since order by e.received_at")
			.param("attempts", attempts).param("institution", institution).param("since", Timestamp.from(since))
			.query(this::row).list();
	}

	private Seat seat(Person p, List<Row> events, Instant now) {
		List<Row> flags = events.stream().filter(e -> e.severity() != Severity.INFO && e.review() != ReviewStatus.DISMISSED).toList();
		Risk risk = RiskEngine.of(events.stream().map(e -> new Flag(e.type(), e.receivedAt(), e.review() == ReviewStatus.DISMISSED)).toList(), now);
		Row last = flags.isEmpty() ? null : flags.getLast();
		SeatStatus status = p.status() == null ? SeatStatus.NOT_STARTED : switch (p.status()) {
			case "CHECKING_IN" -> "PENDING".equals(p.checkIn()) ? SeatStatus.CHECK_IN_WAITING : SeatStatus.CHECKING_IN;
			case "IN_PROGRESS" -> SeatStatus.IN_PROGRESS;
			case "SUBMITTED" -> SeatStatus.SUBMITTED;
			default -> SeatStatus.TERMINATED;
		};
		boolean running = status == SeatStatus.CHECKING_IN || status == SeatStatus.CHECK_IN_WAITING || status == SeatStatus.IN_PROGRESS;
		boolean online = running && p.lastSeenAt() != null && p.missedSince() == null && p.lastSeenAt().isAfter(now.minus(ONLINE));
		String candidate = p.name() == null ? p.email() : p.name();
		PhoneCheckIn phone = status == SeatStatus.CHECKING_IN
				? new PhoneCheckIn(p.phonePaired(), p.phoneFinished(), p.checksDone(), p.checksFailed())
				: null;
		return new Seat(p.attemptId(), p.email(), p.name(), status, p.deadline(), online, risk.score(), risk.level(),
				last == null ? null : alert(last, candidate), flags.size(), phone);
	}

	private List<Alert> alertsFor(List<Row> rows, String institution) {
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<UUID, String> names = jdbc.sql("""
				select a.id, coalesce(u.display_name, u.email, a.candidate_id) as name
				from attempts a left join users u on u.id = a.candidate_id
				where a.id in (:attempts) and a.institution_id = :institution
				""")
			.param("attempts", rows.stream().map(Row::attemptId).distinct().toList())
			.param("institution", institution)
			.query((rs, n) -> Map.entry(rs.getObject("id", UUID.class), rs.getString("name")))
			.list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		List<Alert> alerts = new ArrayList<>();
		for (Row row : rows) {
			alerts.add(alert(row, names.getOrDefault(row.attemptId(), "")));
		}
		return alerts;
	}

	private Alert alert(Row row, String candidate) {
		return new Alert(row.id(), row.attemptId(), candidate, row.type(), row.severity(), row.occurredAt(), row.receivedAt(),
				json.readValue(row.data(), DATA), row.objectKey() == null ? null : storage.presignDownload(row.objectKey(), VIEW_LIFETIME),
				row.review());
	}

	private static final String EVENTS = """
			select e.id, e.attempt_id, e.type, e.severity, e.occurred_at, e.received_at, e.data::text as data, e.review_status,
			       v.object_key
			from proctoring_events e left join evidence v on v.id = e.evidence_id
			""";

	private Row row(ResultSet rs, int n) throws SQLException {
		return new Row(rs.getObject("id", UUID.class), rs.getObject("attempt_id", UUID.class),
				ProctoringEventType.valueOf(rs.getString("type")), Severity.valueOf(rs.getString("severity")),
				rs.getTimestamp("occurred_at").toInstant(), rs.getTimestamp("received_at").toInstant(), rs.getString("data"),
				ReviewStatus.valueOf(rs.getString("review_status")), rs.getString("object_key"));
	}

	private Person person(ResultSet rs, int n) throws SQLException {
		return new Person(rs.getString("email"), rs.getString("user_id"), rs.getString("display_name"),
				rs.getObject("attempt_id", UUID.class), rs.getString("status"), instant(rs, "deadline"),
				instant(rs, "last_seen_at"), instant(rs, "missed_since"), rs.getString("checkin"), rs.getBoolean("phone_paired"),
				rs.getBoolean("phone_finished"), rs.getInt("checks_done"), rs.getInt("checks_failed"));
	}

	private static @Nullable Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp value = rs.getTimestamp(column);
		return value == null ? null : value.toInstant();
	}

}
