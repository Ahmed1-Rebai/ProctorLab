package com.proctorlab.platform.exam;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.environment.EnvironmentCatalog;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.SessionApi.CandidateSession;
import com.proctorlab.platform.exam.SessionApi.InviteResult;
import com.proctorlab.platform.exam.SessionApi.Roster;
import com.proctorlab.platform.exam.SessionApi.SessionDetails;
import com.proctorlab.platform.exam.SessionApi.SessionRequest;
import com.proctorlab.platform.exam.SessionApi.SessionSummary;
import com.proctorlab.platform.identity.CurrentUser;

/** Scheduling sessions and inviting candidates, limited to the current institution. */
@Service
@Transactional
public class ExamSessionService {

	private final ExamRepository exams;

	private final ExamSessionRepository sessions;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final EnvironmentCatalog environments;

	ExamSessionService(ExamRepository exams, ExamSessionRepository sessions, ApplicationEventPublisher events,
			Clock clock, EnvironmentCatalog environments) {
		this.exams = exams;
		this.sessions = sessions;
		this.events = events;
		this.clock = clock;
		this.environments = environments;
	}

	// ── Teacher side ─────────────────────────────────────────────────────

	public SessionDetails schedule(UUID examId, SessionRequest request) {
		Exam exam = exams.findById(examId).orElseThrow(() -> examNotFound(examId));
		if (exam.getItems().isEmpty()) {
			throw ProblemException.conflict("Exam has no questions", "Add at least one question before scheduling a session.");
		}
		Instant now = clock.instant();
		if (!request.endsAt().isAfter(now)) {
			throw ProblemException.badRequest("Invalid window", "The session must end in the future.");
		}
		String title = request.title() == null || request.title().isBlank() ? exam.getTitle() : request.title().strip();
		// A coding task keeps the image built now, whatever is rebuilt later.
		ExamSnapshot snapshot = ExamSnapshot.of(exam).pinned(coding -> environments.latestBuilt(coding.environmentId())
			.orElseThrow(() -> ProblemException.conflict("Environment not ready",
					"The environment of the coding task no longer has a successful build. Build it again before scheduling."))
			.image());
		events.publishEvent(new SessionScheduling(examId, snapshot));
		ExamSession session = new ExamSession(examId, title, request.startsAt(), request.endsAt(), newAccessCode(),
				snapshot, CurrentUser.id(), now);
		return SessionDetails.of(sessions.save(session), now);
	}

	/**
	 * Gives the session the hidden tests and the solution the exam has now (the teacher fixed a test), keeping
	 * the pinned image and everything else. Returns the session's exam as it is now.
	 */
	public ExamSnapshot refreshHiddenTests(UUID sessionId) {
		ExamSession session = find(sessionId);
		Exam exam = exams.findById(session.getExamId()).orElseThrow(() -> examNotFound(session.getExamId()));
		ExamSnapshot current = session.getExam();
		ExamSnapshot refreshed = new ExamSnapshot(current.title(), current.description(), current.durationMinutes(), current.securityLevel(),
				current.items().stream().map(item -> {
					if (!(item.content() instanceof Coding coding)) {
						return item;
					}
					return exam.item(item.id()).map(ExamItem::getContent).filter(Coding.class::isInstance).map(Coding.class::cast)
						.map(fresh -> new ExamSnapshot.Item(item.id(), item.position(), item.points(),
								new Coding(coding.prompt(), coding.environmentId(), coding.image(), fresh.hiddenTests(), fresh.solution(), coding.imageId())))
						.orElse(item);
				}).toList(), current.checkIn());
		session.replaceExam(refreshed);
		// Written now: the grading module reads the snapshot with plain SQL, in this transaction.
		sessions.flush();
		return refreshed;
	}

	@Transactional(readOnly = true)
	public List<SessionSummary> listForExam(UUID examId) {
		if (!exams.existsById(examId)) {
			throw examNotFound(examId);
		}
		Instant now = clock.instant();
		return sessions.findByExamIdOrderByStartsAtDesc(examId).stream().map(s -> SessionSummary.of(s, now)).toList();
	}

	@Transactional(readOnly = true)
	public SessionDetails details(UUID sessionId) {
		return SessionDetails.of(find(sessionId), clock.instant());
	}

	/** How the check-in of a session's candidates ends (from the exam as it was when the session was scheduled). */
	@Transactional(readOnly = true)
	public CheckInPolicy checkInPolicy(UUID sessionId) {
		return find(sessionId).getExam().checkInPolicy();
	}

	public void delete(UUID sessionId) {
		ExamSession session = find(sessionId);
		try {
			sessions.delete(session);
			sessions.flush();
		}
		catch (DataIntegrityViolationException exception) {
			throw ProblemException.conflict("Session already started",
					"Candidates have started this session, so it can no longer be deleted.");
		}
	}

	public InviteResult invite(UUID sessionId, Iterable<String> entries) {
		return invite(sessionId, CandidateEmails.parse(entries));
	}

	public InviteResult importCsv(UUID sessionId, List<String> lines) {
		return invite(sessionId, CandidateEmails.parseCsv(lines));
	}

	private InviteResult invite(UUID sessionId, CandidateEmails emails) {
		ExamSession session = find(sessionId);
		Instant now = clock.instant();
		List<String> added = new ArrayList<>();
		List<String> alreadyInvited = new ArrayList<>();
		for (String email : emails.valid()) {
			(session.invite(email, now) ? added : alreadyInvited).add(email);
		}
		if (!added.isEmpty()) {
			ExamSnapshot exam = session.getExam();
			events.publishEvent(new CandidatesInvited(session.getId(), session.getTitle(), exam.title(),
					session.getStartsAt(), session.getEndsAt(), exam.durationMinutes(), List.copyOf(added)));
		}
		return new InviteResult(added, alreadyInvited, emails.invalid());
	}

	public void uninvite(UUID sessionId, String email) {
		if (!find(sessionId).uninvite(email.toLowerCase(Locale.ROOT))) {
			throw new NotFoundException("Candidate not found", email + " is not invited to this session.");
		}
	}

	// ── Used by the attempt module ───────────────────────────────────────

	/** The session, if it exists in this institution and the email is invited to it. */
	@Transactional(readOnly = true)
	public Optional<CandidateSession> forCandidate(UUID sessionId, String email) {
		Instant now = clock.instant();
		return sessions.findById(sessionId)
			.filter(session -> session.isInvited(email))
			.map(session -> CandidateSession.of(session, now));
	}

	/** Every session the email is invited to, earliest first. */
	@Transactional(readOnly = true)
	public List<CandidateSession> forCandidate(String email) {
		Instant now = clock.instant();
		return sessions.findByCandidate(email).stream().map(session -> CandidateSession.of(session, now)).toList();
	}

	@Transactional(readOnly = true)
	public Roster roster(UUID sessionId) {
		ExamSession session = find(sessionId);
		return new Roster(session.getId(), session.getTitle(), session.getExam(),
				session.getCandidates().stream().map(ExamSession.Candidate::getEmail).toList());
	}

	private ExamSession find(UUID sessionId) {
		return sessions.findById(sessionId)
			.orElseThrow(() -> new NotFoundException("Session not found", "No session with id " + sessionId + " in your institution."));
	}

	private String newAccessCode() {
		String code;
		do {
			code = AccessCodes.generate();
		}
		while (sessions.accessCodeTaken(code));
		return code;
	}

	private static NotFoundException examNotFound(UUID examId) {
		return new NotFoundException("Exam not found", "No exam with id " + examId + " in your institution.");
	}

}
