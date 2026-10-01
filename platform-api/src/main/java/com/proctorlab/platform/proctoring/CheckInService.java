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
import com.proctorlab.platform.proctoring.ProctoringApi.EvidencePurpose;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * The OnVUE-style check-in of Secure Client exams: the candidate consents, takes a selfie and a photo
 * of their student ID, and calibrates their gaze; a proctor compares the photos and approves, which
 * starts the exam time. A rejected check-in can be done again.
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

	CheckInService(AttemptService attempts, UserDirectory users, ObjectStorage storage, JdbcClient jdbc, JsonMapper json, Clock clock,
			AuditLog audit, ApplicationEventPublisher publisher) {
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

	/** Secure Client: submits (or, after a rejection, submits again) the check-in. */
	public CheckInView submit(UUID attemptId, CheckInRequest request) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		Optional<Row> previous = find(attempt.id());
		if (previous.isPresent() && previous.get().status() == CheckInStatus.APPROVED) {
			throw ProblemException.conflict("Already approved", "Your check-in was approved: the exam has started.");
		}
		requirePhoto(attempt.id(), request.selfieEvidenceId(), EvidencePurpose.SELFIE);
		requirePhoto(attempt.id(), request.idCardEvidenceId(), EvidencePurpose.ID_CARD);
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				insert into checkins (attempt_id, institution_id, status, consent_version, consented_at, selfie_evidence_id,
				                      id_evidence_id, calibration, submitted_at)
				values (:attempt, :institution, 'PENDING', :consent, :now, :selfie, :idCard, cast(:calibration as jsonb), :now)
				on conflict (attempt_id) do update set status = 'PENDING', consent_version = :consent, consented_at = :now,
				  selfie_evidence_id = :selfie, id_evidence_id = :idCard, calibration = cast(:calibration as jsonb),
				  submitted_at = :now, reviewed_by = null, reviewed_at = null, reject_reason = null
				""")
			.param("attempt", attempt.id())
			.param("institution", institution)
			.param("consent", request.consentVersion())
			.param("now", now)
			.param("selfie", request.selfieEvidenceId())
			.param("idCard", request.idCardEvidenceId())
			.param("calibration", json.writeValueAsString(request.calibration()))
			.update();
		publisher.publishEvent(new SeatChanged(attempt.id(), institution));
		return view(find(attempt.id()).orElseThrow());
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
		Map<String, UserAccount> people = users.byId(rows.stream().map(Row::candidateId).toList());
		return rows.stream().map(row -> {
			UserAccount person = people.get(row.candidateId());
			return new CheckInReview(row.attemptId(), row.candidateId(), person == null ? null : person.getDisplayName(),
					person == null ? null : person.getEmail(), row.status(), row.submittedAt().toInstant(),
					row.selfieKey() == null ? null : storage.presignDownload(row.selfieKey(), VIEW_LIFETIME),
					row.idCardKey() == null ? null : storage.presignDownload(row.idCardKey(), VIEW_LIFETIME),
					row.reviewedAt() == null ? null : row.reviewedAt().toInstant(), row.rejectReason());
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
		jdbc.sql("update checkins set status = :status, reviewed_by = :by, reviewed_at = :now, reject_reason = :reason where attempt_id = :attempt")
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
			@Nullable String idCardKey, String calibration, Timestamp reviewedAt, String rejectReason) {
	}

	private static final String SELECT = """
			select c.attempt_id, (select candidate_id from attempts where id = c.attempt_id) as candidate_id, c.status,
			       c.submitted_at, s.object_key as selfie_key, i.object_key as id_key, c.calibration::text as calibration,
			       c.reviewed_at, c.reject_reason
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
				rs.getTimestamp("reviewed_at"), rs.getString("reject_reason"));
	}

	private CheckInView view(Row row) {
		return new CheckInView(row.status(), row.submittedAt().toInstant(), row.rejectReason(),
				json.readValue(row.calibration(), Calibration.class));
	}

}
