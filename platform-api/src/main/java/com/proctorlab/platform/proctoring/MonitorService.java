package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptService.AttemptInfo;
import com.proctorlab.platform.attempt.AttemptStatus;
import com.proctorlab.platform.audit.AuditLog;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.proctoring.MonitorApi.Alert;
import com.proctorlab.platform.proctoring.MonitorApi.MessageKind;
import com.proctorlab.platform.proctoring.MonitorApi.MessageRequest;
import com.proctorlab.platform.proctoring.MonitorApi.MonitorSnapshot;
import com.proctorlab.platform.proctoring.MonitorApi.ProctorMessage;
import com.proctorlab.platform.proctoring.MonitorApi.ReviewRequest;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * The proctor's side of a live session: the whole session at a glance, and the actions on it
 * (review a flag, write to a candidate, warn, end an attempt). Every action is audited.
 */
@Service
@Transactional
public class MonitorService {

	private static final int ALERTS = 50;

	private final ExamSessionService sessions;

	private final AttemptService attempts;

	private final MonitorQueries queries;

	private final EventLog events;

	private final AuditLog audit;

	private final JdbcClient jdbc;

	private final ApplicationEventPublisher publisher;

	private final Clock clock;

	MonitorService(ExamSessionService sessions, AttemptService attempts, MonitorQueries queries, EventLog events, AuditLog audit,
			JdbcClient jdbc, ApplicationEventPublisher publisher, Clock clock) {
		this.sessions = sessions;
		this.attempts = attempts;
		this.queries = queries;
		this.events = events;
		this.audit = audit;
		this.jdbc = jdbc;
		this.publisher = publisher;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public MonitorSnapshot snapshot(UUID sessionId) {
		var session = sessions.details(sessionId); // 404 unless the session is in the proctor's institution
		String institution = institution();
		Instant now = clock.instant();
		return new MonitorSnapshot(sessionId, session.title(), session.examTitle(), now, queries.seats(sessionId, institution, now),
				queries.alerts(sessionId, institution, ALERTS));
	}

	/** Confirms or dismisses a flag; dismissed flags no longer count in the risk score. */
	public Alert review(UUID eventId, ReviewRequest request) {
		String institution = institution();
		UUID attemptId = jdbc.sql("""
				update proctoring_events set review_status = :status, reviewed_by = :by, reviewed_at = :now, review_note = :note
				where id = :id and institution_id = :institution returning attempt_id
				""")
			.param("status", request.status().name())
			.param("by", CurrentUser.id())
			.param("now", Timestamp.from(clock.instant()))
			.param("note", request.note())
			.param("id", eventId)
			.param("institution", institution)
			.query(UUID.class).optional()
			.orElseThrow(() -> new NotFoundException("Event not found", "No event with id " + eventId + "."));
		audit.record("EVENT_" + request.status().name(),
				"EVENT", eventId, request.note() == null ? Map.of() : Map.of("note", request.note()));
		publisher.publishEvent(new SeatChanged(attemptId, institution));
		return queries.alertsByIds(List.of(eventId), institution).getFirst();
	}

	/** A message or a warning to a candidate taking the exam. */
	public ProctorMessage message(UUID attemptId, MessageRequest request) {
		if (request.kind() == MessageKind.TERMINATED) {
			throw ProblemException.badRequest("Invalid message", "End the attempt to send that message.");
		}
		AttemptInfo attempt = attempts.info(attemptId);
		if (attempt.status() != AttemptStatus.IN_PROGRESS && attempt.status() != AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Not running", "This candidate is no longer taking the exam.");
		}
		ProctorMessage message = send(attempt, request.kind(), request.text());
		if (request.kind() == MessageKind.WARNING) {
			Instant now = clock.instant();
			events.record(attemptId, institution(), ProctoringEventType.WARNING_SENT, EventSource.SERVER, now, now, null, Map.of("text", request.text()));
		}
		audit.record(request.kind() == MessageKind.WARNING ? "CANDIDATE_WARNED" : "MESSAGE_SENT", "ATTEMPT", attemptId, Map.of("text", request.text()));
		return message;
	}

	/** Ends the attempt: the answers saved so far are graded, and the candidate is told why. */
	public ProctorMessage terminate(UUID attemptId, String reason) {
		AttemptInfo attempt = attempts.terminate(attemptId);
		Instant now = clock.instant();
		events.record(attemptId, institution(), ProctoringEventType.ATTEMPT_TERMINATED, EventSource.SERVER, now, now, null, Map.of("reason", reason));
		audit.record("ATTEMPT_TERMINATED", "ATTEMPT", attemptId, Map.of("reason", reason));
		return send(attempt, MessageKind.TERMINATED, reason);
	}

	/** The candidate's messages (the Secure Client reads them after reconnecting). */
	@Transactional(readOnly = true)
	public List<ProctorMessage> messagesFor(UUID attemptId) {
		AttemptInfo attempt = attempts.mine(attemptId);
		return jdbc.sql("select id, attempt_id, kind, text, sent_at from proctor_messages where attempt_id = :attempt order by sent_at")
			.param("attempt", attempt.id())
			.query((rs, n) -> new ProctorMessage(rs.getObject("id", UUID.class), rs.getObject("attempt_id", UUID.class),
					MessageKind.valueOf(rs.getString("kind")), rs.getString("text"), rs.getTimestamp("sent_at").toInstant()))
			.list();
	}

	private ProctorMessage send(AttemptInfo attempt, MessageKind kind, String text) {
		ProctorMessage message = new ProctorMessage(UUID.randomUUID(), attempt.id(), kind, text, clock.instant());
		jdbc.sql("""
				insert into proctor_messages (id, institution_id, attempt_id, kind, text, sent_by, sent_at)
				values (:id, :institution, :attempt, :kind, :text, :by, :at)
				""")
			.param("id", message.id())
			.param("institution", institution())
			.param("attempt", attempt.id())
			.param("kind", kind.name())
			.param("text", text)
			.param("by", CurrentUser.id())
			.param("at", Timestamp.from(message.sentAt()))
			.update();
		publisher.publishEvent(new MessageSent(attempt.candidateId(), message));
		return message;
	}

	private static String institution() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

}
