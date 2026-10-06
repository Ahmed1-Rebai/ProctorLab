package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptService.MonitoredAttempt;
import com.proctorlab.platform.audit.AuditLog;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.identity.UserAccount;
import com.proctorlab.platform.identity.UserDirectory;
import com.proctorlab.platform.proctoring.CheckInApi.Calibration;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInRequest;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInReview;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInStatus;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInView;
import com.proctorlab.platform.proctoring.CheckInApi.DecidedBy;
import com.proctorlab.platform.proctoring.MobileCheckInApi.CheckKind;
import com.proctorlab.platform.proctoring.MobileCheckInApi.CheckView;
import com.proctorlab.platform.proctoring.MobileCheckInApi.Progress;
import com.proctorlab.platform.exam.CheckInPolicy;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.verification.Verdicts.Status;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidencePurpose;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * The OnVUE-style check-in of Secure Client exams: the candidate consents, checks in on their phone (a live selfie, an
 * identity document, the room; see {@link CheckInChecks}) or, without a phone, with the webcam, the face at the computer
 * is matched with the selfie, and the gaze is calibrated. Then a proctor approves, or the system does when the exam allows
 * it and every check passed; that starts the exam time. A rejected check-in can be done again.
 */
@Service
@Transactional(noRollbackFor = ProblemException.class)
public class CheckInService {

	private static final Duration VIEW_LIFETIME = Duration.ofMinutes(10);

	private final AttemptService attempts;

	private final UserDirectory users;

	private final ObjectStorage storage;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	private final AuditLog audit;

	private final ApplicationEventPublisher publisher;

	private final CheckInChecks checks;

	private final ExamSessionService sessions;

	CheckInService(AttemptService attempts, UserDirectory users, ObjectStorage storage, JdbcClient jdbc, JsonMapper json, Clock clock,
			AuditLog audit, ApplicationEventPublisher publisher, CheckInChecks checks, ExamSessionService sessions) {
		this.checks = checks;
		this.sessions = sessions;
		this.attempts = attempts;
		this.users = users;
		this.storage = storage;
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.audit = audit;
		this.publisher = publisher;
	}

	/** Secure Client: the candidate's check-in, if submitted. */
	public CheckInView mine(UUID attemptId) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		return find(attempt.id()).map(this::view)
			.orElseThrow(() -> new NotFoundException("No check-in", "The check-in has not been submitted yet."));
	}

	/**
	 * Secure Client: finishes (or, after a rejection, finishes again) the check-in. With a phone, its checks must all be done
	 * and the face at the computer checked; the exam then starts by itself when the exam allows it and every check passed.
	 * Without a phone, the webcam's photos are analysed too, and a proctor decides.
	 */
	public CheckInView submit(UUID attemptId, CheckInRequest request) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		Optional<Row> previous = find(attempt.id());
		if (previous.isPresent() && previous.get().status() == CheckInStatus.APPROVED) {
			throw ProblemException.conflict("Already approved", "Your check-in was approved: the exam has started.");
		}
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		CheckInPolicy policy = sessions.checkInPolicy(attempt.sessionId());
		boolean phone = request.selfieEvidenceId() == null;
		UUID selfie;
		UUID idCard;
		if (phone) {
			Progress progress = checks.progress(attempt.id(), policy, false);
			if (!progress.ready()) {
				throw ProblemException.conflict("Phone check-in not finished",
						"Finish the check-in on your phone first: " + missing(progress) + ".");
			}
			CheckView desk = progress.checks().stream().filter(c -> c.kind() == CheckKind.DESK_FACE).findFirst()
				.orElseThrow(() -> ProblemException.conflict("Face not checked", "Look at the camera so that we can check it is you at the computer."));
			if (desk.status() == Status.FAILED) {
				throw ProblemException.conflict("Face not checked", desk.issues().isEmpty() ? "Look at the camera again." : desk.issues().getFirst().message());
			}
			selfie = checks.firstPhoto(attempt.id(), CheckKind.SELFIE).orElse(null);
			idCard = checks.firstPhoto(attempt.id(), CheckKind.DOCUMENT).orElse(null);
		}
		else {
			requirePhoto(attempt.id(), request.selfieEvidenceId(), EvidencePurpose.SELFIE);
			requirePhoto(attempt.id(), request.idCardEvidenceId(), EvidencePurpose.ID_CARD);
			selfie = request.selfieEvidenceId();
			idCard = request.idCardEvidenceId();
			checks.fromComputer(attempt.id(), institution, selfie, idCard);
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				insert into checkins (attempt_id, institution_id, status, consent_version, consented_at, selfie_evidence_id,
				                      id_evidence_id, calibration, submitted_at)
				values (:attempt, :institution, 'PENDING', :consent, :now, :selfie, :idCard, cast(:calibration as jsonb), :now)
				on conflict (attempt_id) do update set status = 'PENDING', consent_version = :consent, consented_at = :now,
				  selfie_evidence_id = :selfie, id_evidence_id = :idCard, calibration = cast(:calibration as jsonb),
				  submitted_at = :now, reviewed_by = null, reviewed_at = null, reject_reason = null, decided_by = 'PROCTOR'
				""")
			.param("attempt", attempt.id())
			.param("institution", institution)
			.param("consent", request.consentVersion())
			.param("now", now)
			.param("selfie", selfie)
			.param("idCard", idCard)
			.param("calibration", json.writeValueAsString(request.calibration()))
			.update();
		if (phone && policy.approval() == CheckInPolicy.Approval.AUTOMATIC && allPassed(attempt.id(), policy)) {
			jdbc.sql("update checkins set status = 'APPROVED', decided_by = 'AUTOMATIC', reviewed_at = :now where attempt_id = :attempt")
				.param("now", now).param("attempt", attempt.id()).update();
			attempts.beginAfterCheckIn(attempt.id());
			audit.record("CHECKIN_AUTO_APPROVED", "ATTEMPT", attempt.id(), Map.of("checks", "all passed"));
		}
		publisher.publishEvent(new SeatChanged(attempt.id(), institution));
		return view(find(attempt.id()).orElseThrow());
	}

	/** Every check the exam requires, and the face at the computer, passed (none uncertain). */
	private boolean allPassed(UUID attemptId, CheckInPolicy policy) {
		Progress progress = checks.progress(attemptId, policy, false);
		java.util.Set<CheckKind> passed = progress.checks().stream().filter(c -> c.status() == Status.PASSED).map(CheckView::kind)
			.collect(java.util.stream.Collectors.toSet());
		java.util.List<CheckKind> needed = new java.util.ArrayList<>(progress.required());
		needed.add(CheckKind.DESK_FACE);
		return passed.containsAll(needed);
	}

	private static String missing(Progress progress) {
		java.util.Set<CheckKind> done = progress.checks().stream().filter(c -> c.status() != Status.FAILED).map(CheckView::kind)
			.collect(java.util.stream.Collectors.toSet());
		return progress.required().stream().filter(k -> !done.contains(k)).map(k -> switch (k) {
			case SELFIE -> "the selfie";
			case DOCUMENT -> "the identity document";
			case ROOM_DESK -> "the desk";
			case DESK_FACE -> "your face at the computer";
			default -> "the " + k.name().substring("ROOM_".length()).toLowerCase() + " side of the room";
		}).collect(java.util.stream.Collectors.joining(", "));
	}

	/** Proctors: the check-ins of a session, waiting ones first. */
	@Transactional(readOnly = true)
	public List<CheckInReview> forSession(UUID sessionId) {
		List<Row> rows = jdbc.sql(SELECT + """
				join attempts a on a.id = c.attempt_id
				where a.session_id = :session and c.institution_id = :institution
				order by case c.status when 'PENDING' then 0 else 1 end, c.submitted_at
				""")
			.param("session", sessionId)
			.param("institution", CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new))
			.query(this::row)
			.list();
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<String, UserAccount> people = users.byId(rows.stream().map(Row::candidateId).toList());
		CheckInPolicy policy = sessions.checkInPolicy(sessionId);
		return rows.stream().map(row -> {
			UserAccount person = people.get(row.candidateId());
			return new CheckInReview(row.attemptId(), row.candidateId(), person == null ? null : person.getDisplayName(),
					person == null ? null : person.getEmail(), row.status(), row.submittedAt().toInstant(),
					row.selfieKey() == null ? null : storage.presignDownload(row.selfieKey(), VIEW_LIFETIME),
					row.idCardKey() == null ? null : storage.presignDownload(row.idCardKey(), VIEW_LIFETIME),
					row.reviewedAt() == null ? null : row.reviewedAt().toInstant(), row.rejectReason(), row.decidedBy(),
					checks.progress(row.attemptId(), policy, true));
		}).toList();
	}

	/** Proctors: the photos match; the exam time starts now. */
	public void approve(UUID attemptId) {
		review(attemptId, CheckInStatus.APPROVED, null);
		attempts.beginAfterCheckIn(attemptId);
		audit.record("CHECKIN_APPROVED", "ATTEMPT", attemptId, Map.of());
	}

	/** Proctors: the candidate must check in again, for this reason. */
	public void reject(UUID attemptId, String reason) {
		review(attemptId, CheckInStatus.REJECTED, reason);
		checks.restart(attemptId);
		audit.record("CHECKIN_REJECTED", "ATTEMPT", attemptId, Map.of("reason", reason));
		publisher.publishEvent(new SeatChanged(attemptId, CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new)));
	}

	private void review(UUID attemptId, CheckInStatus decision, String reason) {
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		Row row = jdbc.sql(SELECT + " where c.attempt_id = :attempt and c.institution_id = :institution for update of c")
			.param("attempt", attemptId)
			.param("institution", institution)
			.query(this::row)
			.optional()
			.orElseThrow(() -> new NotFoundException("No check-in", "No check-in for attempt " + attemptId + "."));
		if (row.status() != CheckInStatus.PENDING) {
			throw ProblemException.conflict("Already reviewed", "This check-in was already " + row.status().name().toLowerCase() + ".");
		}
		jdbc.sql("""
				update checkins set status = :status, reviewed_by = :by, reviewed_at = :now, reject_reason = :reason, decided_by = 'PROCTOR'
				where attempt_id = :attempt
				""")
			.param("status", decision.name())
			.param("by", CurrentUser.id())
			.param("now", Timestamp.from(clock.instant()))
			.param("reason", reason)
			.param("attempt", attemptId)
			.update();
	}

	private void requirePhoto(UUID attemptId, UUID evidenceId, EvidencePurpose purpose) {
		boolean found = jdbc.sql("select count(*) from evidence where id = :id and attempt_id = :attempt and purpose = :purpose")
			.param("id", evidenceId)
			.param("attempt", attemptId)
			.param("purpose", purpose.name())
			.query(Integer.class)
			.single() == 1;
		if (!found) {
			throw ProblemException.badRequest("Invalid check-in",
					"The " + (purpose == EvidencePurpose.SELFIE ? "selfie" : "ID photo") + " was not uploaded for this attempt.");
		}
	}

	private record Row(UUID attemptId, String candidateId, CheckInStatus status, Timestamp submittedAt, @Nullable String selfieKey,
			@Nullable String idCardKey, String calibration, Timestamp reviewedAt, String rejectReason, DecidedBy decidedBy) {
	}

	private static final String SELECT = """
			select c.attempt_id, (select candidate_id from attempts where id = c.attempt_id) as candidate_id, c.status,
			       c.submitted_at, s.object_key as selfie_key, i.object_key as id_key, c.calibration::text as calibration,
			       c.reviewed_at, c.reject_reason, c.decided_by
			from checkins c
			left join evidence s on s.id = c.selfie_evidence_id
			left join evidence i on i.id = c.id_evidence_id
			""";

	private Optional<Row> find(UUID attemptId) {
		return jdbc.sql(SELECT + " where c.attempt_id = :attempt").param("attempt", attemptId).query(this::row).optional();
	}

	private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Row(rs.getObject("attempt_id", UUID.class), rs.getString("candidate_id"), CheckInStatus.valueOf(rs.getString("status")),
				rs.getTimestamp("submitted_at"), rs.getString("selfie_key"), rs.getString("id_key"), rs.getString("calibration"),
				rs.getTimestamp("reviewed_at"), rs.getString("reject_reason"), DecidedBy.valueOf(rs.getString("decided_by")));
	}

	private CheckInView view(Row row) {
		return new CheckInView(row.status(), row.submittedAt().toInstant(), row.rejectReason(),
				json.readValue(row.calibration(), Calibration.class), row.decidedBy());
	}

}
