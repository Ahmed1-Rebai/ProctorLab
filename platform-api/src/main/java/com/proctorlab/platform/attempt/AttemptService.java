package com.proctorlab.platform.attempt;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.attempt.AttemptApi.AttemptView;
import com.proctorlab.platform.attempt.AttemptApi.CandidateStatus;
import com.proctorlab.platform.attempt.AttemptApi.MySession;
import com.proctorlab.platform.attempt.AttemptApi.Question;
import com.proctorlab.platform.attempt.AttemptApi.ResultRow;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamApi;
import com.proctorlab.platform.exam.ExamImages;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.exam.MultipleChoice;
import com.proctorlab.platform.exam.SecurityLevel;
import com.proctorlab.platform.exam.SessionApi.CandidateSession;
import com.proctorlab.platform.exam.SessionApi.Roster;
import com.proctorlab.platform.exam.SessionApi.SessionDetails;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.identity.UserAccount;
import com.proctorlab.platform.identity.UserDirectory;

/**
 * Candidates sitting sessions. Time is always the server's: an attempt past its deadline accepts no
 * more answers and is submitted with what was saved, whenever it is next read.
 */
@Service
// A 409 raised after an expired attempt was submitted automatically must not undo that submission.
@Transactional(noRollbackFor = ProblemException.class)
public class AttemptService {

	/** Result of starting: the attempt, and whether it was created now or resumed. */
	public record Started(AttemptView attempt, boolean created) {
	}

	/** A running attempt the Secure Client monitors. */
	public record MonitoredAttempt(UUID id, UUID sessionId) {
	}

	private final AttemptRepository attempts;

	private final ExamSessionService sessions;

	private final UserDirectory users;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	private final ExamImages images;

	private final com.proctorlab.platform.billing.Payments seats;

	AttemptService(AttemptRepository attempts, ExamSessionService sessions, UserDirectory users, Clock clock,
			ApplicationEventPublisher events, ExamImages images, com.proctorlab.platform.billing.Payments seats) {
		this.seats = seats;
		this.images = images;
		this.attempts = attempts;
		this.sessions = sessions;
		this.users = users;
		this.clock = clock;
		this.events = events;
	}

	/** Tells the live dashboard (after the transaction commits). */
	private void changed(Attempt attempt) {
		events.publishEvent(new AttemptChanged(attempt.getId(), attempt.getSessionId(), attempt.getInstitutionId()));
	}

	public List<MySession> mySessions() {
		List<CandidateSession> invited = sessions.forCandidate(CurrentUser.email());
		Map<UUID, Attempt> mine = attempts
			.findByCandidateIdAndSessionIdIn(CurrentUser.id(), invited.stream().map(CandidateSession::id).toList())
			.stream().collect(Collectors.toMap(Attempt::getSessionId, Function.identity()));
		return invited.stream().map(session -> {
			Attempt attempt = mine.get(session.id());
			if (attempt != null) {
				finishIfExpired(attempt, session.exam());
			}
			ExamSnapshot exam = session.exam();
			boolean pending = attempt != null && gradingPending(attempt, exam);
			return new MySession(session.id(), session.title(), exam.title(), session.startsAt(), session.endsAt(),
					exam.durationMinutes(), exam.items().size(), exam.securityLevel(), session.status(),
					attempt == null ? null : attempt.getId(), attempt == null ? null : attempt.getStatus(),
					attempt == null ? null : attempt.getDeadline(), attempt == null || pending ? null : attempt.getScore(),
					exam.maxScore(), pending);
		}).toList();
	}

	/** Starts (or resumes) from the web app; exams that need the Secure Client are refused. */
	public Started start(UUID sessionId, String accessCode) {
		CandidateSession session = invitedSession(sessionId);
		requireAllowedClient(session);
		return start(session, accessCode, ClientKind.BROWSER, null);
	}

	/** Starts (or resumes) from the Secure Client, for the session its token was issued for. */
	public Started startFromSecureClient(String accessCode, DeviceReport device) {
		UUID sessionId = CurrentUser.clientSessionId()
			.orElseThrow(() -> ProblemException.forbidden("Secure Client only", "Start this exam from the ProctorLab Secure Client."));
		CandidateSession session = invitedSession(sessionId);
		if (session.exam().securityLevel() != SecurityLevel.SECURE_CLIENT) {
			throw ProblemException.conflict("Browser exam", "This exam is taken in the web browser, not in the Secure Client.");
		}
		List<String> problems = device.problems();
		if (!problems.isEmpty()) {
			throw ProblemException.conflict("System check failed", String.join(" ", problems));
		}
		return start(session, accessCode, ClientKind.SECURE_CLIENT, device);
	}

	/** The Secure Client's session and the candidate's attempt in it, if any. */
	public MySession secureClientSession() {
		UUID sessionId = CurrentUser.clientSessionId()
			.orElseThrow(() -> ProblemException.forbidden("Secure Client only", "This page is for the ProctorLab Secure Client."));
		return mySessions().stream().filter(s -> s.sessionId().equals(sessionId)).findFirst()
			.orElseThrow(() -> new NotFoundException("Session not found", "You are not invited to this session."));
	}

	private Started start(CandidateSession session, String accessCode, ClientKind client, DeviceReport device) {
		UUID sessionId = session.id();
		var existing = attempts.findBySessionIdAndCandidateId(sessionId, CurrentUser.id());
		if (existing.isPresent()) {
			Attempt attempt = existing.get();
			finishIfExpired(attempt, session.exam());
			if (attempt.getStatus() == AttemptStatus.SUBMITTED || attempt.getStatus() == AttemptStatus.TERMINATED) {
				throw ProblemException.conflict("Already submitted", "You have already submitted this exam.");
			}
			return new Started(view(attempt, session), false);
		}
		if (!session.accessCode().equalsIgnoreCase(accessCode.strip())) {
			throw ProblemException.forbidden("Wrong access code", "Check the code given by your proctor and try again.");
		}
		switch (session.status()) {
			case SCHEDULED -> throw ProblemException.conflict("Not open yet", "This session opens at " + session.startsAt() + ".");
			case CLOSED -> throw ProblemException.conflict("Session closed", "This session closed at " + session.endsAt() + ".");
			case OPEN -> {
			}
		}
		// Paid for (or free, or under a contract): a seat must remain for this candidate.
		seats.requireSeat(sessionId);
		Instant now = clock.instant();
		Attempt attempt = client == ClientKind.SECURE_CLIENT
				? Attempt.checkingIn(sessionId, CurrentUser.id(), now, session.exam().maxScore(), device)
				: new Attempt(sessionId, CurrentUser.id(), now, now, deadline(now, session.exam().durationMinutes(), session.endsAt()),
						session.exam().maxScore(), client, device);
		try {
			attempts.saveAndFlush(attempt);
		}
		catch (DataIntegrityViolationException alreadyStarted) {
			// Two start requests at once: the other one won, continue with its attempt.
			attempt = attempts.findBySessionIdAndCandidateId(sessionId, CurrentUser.id()).orElseThrow();
			return new Started(view(attempt, session), false);
		}
		changed(attempt);
		return new Started(view(attempt, session), true);
	}

	public AttemptView view(UUID attemptId) {
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		finishIfExpired(attempt, session.exam());
		return view(attempt, session);
	}

	/** The picture of one question of the candidate's own attempt. */
	@Transactional(readOnly = true)
	public ExamApi.ImageData questionImage(UUID attemptId, UUID itemId) {
		Attempt attempt = attempts.findById(attemptId)
			.filter(a -> a.getCandidateId().equals(CurrentUser.id()))
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + " is yours."));
		CandidateSession session = sessionOf(attempt);
		UUID imageId = session.exam().item(itemId).map(item -> switch (item.content()) {
			case MultipleChoice mcq -> mcq.imageId();
			case Coding coding -> coding.imageId();
		}).orElse(null);
		if (imageId == null) {
			throw new NotFoundException("Picture not found", "This question has no picture.");
		}
		return images.read(imageId);
	}

	public void answer(UUID attemptId, UUID itemId, List<String> selected) {
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		refuseIfClosed(attempt, session.exam());
		ExamSnapshot.Item item = session.exam().item(itemId)
			.orElseThrow(() -> new NotFoundException("Question not found", "No question with id " + itemId + " in this exam."));
		Set<String> chosen = new HashSet<>(selected);
		switch (item.content()) {
			case MultipleChoice question -> {
				Set<String> options = question.options().stream().map(MultipleChoice.Option::id).collect(Collectors.toSet());
				if (!options.containsAll(chosen)) {
					throw ProblemException.badRequest("Unknown option", "Choose among the options of this question.");
				}
				if (!question.multipleAnswers() && chosen.size() > 1) {
					throw ProblemException.badRequest("One answer only", "This question accepts a single answer.");
				}
			}
			case Coding coding -> throw ProblemException.badRequest("No answer to save",
					"Your work on a coding task is your workspace; it is saved automatically.");
		}
		attempt.answer(itemId, chosen.stream().sorted().toList(), clock.instant());
	}

	public AttemptView submit(UUID attemptId) {
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		refuseIfClosed(attempt, session.exam());
		attempt.submit(Grader.grade(session.exam(), attempt.getAnswers()), clock.instant(), false);
		changed(attempt);
		return view(attempt, session);
	}

	/**
	 * For the proctoring endpoints: the current Secure Client's own attempt, still running. The attempt
	 * stays locked until the caller's transaction ends, so its batches are handled one at a time.
	 */
	public MonitoredAttempt runningSecureClientAttempt(UUID attemptId) {
		if (!CurrentUser.isSecureClient()) {
			throw ProblemException.forbidden("Secure Client only", "Only the ProctorLab Secure Client reports proctoring events.");
		}
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		// Monitoring starts with the check-in, before the exam time.
		if (attempt.getStatus() != AttemptStatus.CHECKING_IN) {
			refuseIfClosed(attempt, session.exam());
		}
		return new MonitoredAttempt(attempt.getId(), session.id());
	}

	/**
	 * For proctors: the check-in was approved, so the exam time starts now. The deadline is the exam
	 * duration from now, but never later than the end of the session.
	 */
	public void beginAfterCheckIn(UUID attemptId) {
		Attempt attempt = attempts.findByIdForUpdate(attemptId)
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + "."));
		if (attempt.getStatus() != AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Not checking in", "This attempt is not waiting for its check-in.");
		}
		SessionDetails session = sessions.details(attempt.getSessionId());
		Instant now = clock.instant();
		if (!now.isBefore(session.endsAt())) {
			throw ProblemException.conflict("Session closed", "This session closed at " + session.endsAt() + ".");
		}
		attempt.begin(now, deadline(now, session.durationMinutes(), session.endsAt()));
		changed(attempt);
	}

	private static Instant deadline(Instant start, int durationMinutes, Instant sessionEnd) {
		Instant byDuration = start.plusSeconds(60L * durationMinutes);
		return byDuration.isBefore(sessionEnd) ? byDuration : sessionEnd;
	}

	/** The current candidate's own attempt, whatever its state (e.g. to read messages after it ended). */
	public AttemptInfo mine(UUID attemptId) {
		Attempt attempt = attempts.findById(attemptId)
			.filter(a -> a.getCandidateId().equals(CurrentUser.id()))
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + " is yours."));
		return new AttemptInfo(attempt.getId(), attempt.getSessionId(), attempt.getCandidateId(), attempt.getStatus(), attempt.getDeadline());
	}

	/** For proctors: whose attempt this is, in which session. */
	public record AttemptInfo(UUID id, UUID sessionId, String candidateId, AttemptStatus status, @Nullable Instant deadline) {
	}

	/** For proctors: an attempt of the current institution. */
	public AttemptInfo info(UUID attemptId) {
		Attempt attempt = attempts.findById(attemptId)
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + "."));
		return new AttemptInfo(attempt.getId(), attempt.getSessionId(), attempt.getCandidateId(), attempt.getStatus(), attempt.getDeadline());
	}

	/** For proctors: ends a running attempt (or a check-in), grading the answers saved so far. */
	public AttemptInfo terminate(UUID attemptId) {
		Attempt attempt = attempts.findByIdForUpdate(attemptId)
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + "."));
		ExamSnapshot exam = sessions.roster(attempt.getSessionId()).exam();
		finishIfExpired(attempt, exam);
		if (attempt.getStatus() != AttemptStatus.IN_PROGRESS && attempt.getStatus() != AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Not running", "This attempt is already over.");
		}
		attempt.terminate(Grader.grade(exam, attempt.getAnswers()), clock.instant(), CurrentUser.id());
		changed(attempt);
		return new AttemptInfo(attempt.getId(), attempt.getSessionId(), attempt.getCandidateId(), attempt.getStatus(), attempt.getDeadline());
	}

	/** Whether the attempt exists in the current institution. */
	public boolean exists(UUID attemptId) {
		return attempts.existsById(attemptId);
	}

	/** One row per invited candidate (plus anyone removed after starting), for the teacher. */
	public List<ResultRow> results(UUID sessionId) {
		Roster roster = sessions.roster(sessionId);
		List<Attempt> sessionAttempts = attempts.findBySessionId(sessionId);
		sessionAttempts.forEach(attempt -> finishIfExpired(attempt, roster.exam()));
		Map<String, UserAccount> people = users.byId(sessionAttempts.stream().map(Attempt::getCandidateId).toList());
		Map<String, Attempt> byEmail = new LinkedHashMap<>();
		for (Attempt attempt : sessionAttempts) {
			UserAccount person = people.get(attempt.getCandidateId());
			byEmail.put(person != null && person.getEmail() != null ? person.getEmail().toLowerCase() : attempt.getCandidateId(), attempt);
		}
		BigDecimal maxScore = roster.exam().maxScore();
		List<ResultRow> rows = new ArrayList<>();
		for (String email : roster.candidateEmails()) {
			Attempt attempt = byEmail.remove(email);
			rows.add(row(email, attempt, attempt == null ? null : people.get(attempt.getCandidateId()), roster.exam(), maxScore));
		}
		byEmail.forEach((email, attempt) -> rows.add(row(email, attempt, people.get(attempt.getCandidateId()), roster.exam(), maxScore)));
		rows.sort(Comparator.comparing(ResultRow::email));
		return rows;
	}

	private static ResultRow row(String email, Attempt attempt, UserAccount person, ExamSnapshot exam, BigDecimal maxScore) {
		if (attempt == null) {
			return new ResultRow(null, email, null, CandidateStatus.NOT_STARTED, null, null, false, null, maxScore, null, false);
		}
		CandidateStatus status = switch (attempt.getStatus()) {
			case CHECKING_IN -> CandidateStatus.CHECKING_IN;
			case IN_PROGRESS -> CandidateStatus.IN_PROGRESS;
			case SUBMITTED -> CandidateStatus.SUBMITTED;
			case TERMINATED -> CandidateStatus.TERMINATED;
		};
		return new ResultRow(attempt.getId(), email, person == null ? null : person.getDisplayName(), status, attempt.getStartedAt(),
				attempt.getSubmittedAt(), attempt.isAutoSubmitted(), attempt.getScore(), attempt.getMaxScore(), attempt.getCodingPoints(),
				gradingPending(attempt, exam));
	}

	private void refuseIfClosed(Attempt attempt, ExamSnapshot exam) {
		if (finishIfExpired(attempt, exam)) {
			throw ProblemException.conflict("Time is up",
					"The deadline has passed. Your saved answers were submitted automatically.");
		}
		if (attempt.getStatus() == AttemptStatus.SUBMITTED) {
			throw ProblemException.conflict("Already submitted", "This exam has been submitted; answers can no longer change.");
		}
		if (attempt.getStatus() == AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Check-in not approved", "The exam starts once a proctor has approved your check-in.");
		}
		if (attempt.getStatus() == AttemptStatus.TERMINATED) {
			throw ProblemException.conflict("Exam ended", "A proctor ended your exam. Your answers saved until then were kept.");
		}
	}

	/** Submits an attempt whose deadline has passed, with the answers saved before it. */
	private boolean finishIfExpired(Attempt attempt, ExamSnapshot exam) {
		if (attempt.isExpired(clock.instant())) {
			attempt.submit(Grader.grade(exam, attempt.getAnswers()), attempt.getDeadline(), true);
			changed(attempt);
			return true;
		}
		return false;
	}

	/** The current candidate's attempt, locked: every caller may change it (see findByIdForUpdate). */
	private Attempt own(UUID attemptId) {
		return attempts.findByIdForUpdate(attemptId)
			.filter(attempt -> attempt.getCandidateId().equals(CurrentUser.id()))
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + " is yours."));
	}

	private CandidateSession sessionOf(Attempt attempt) {
		CandidateSession session = sessions.forCandidate(attempt.getSessionId(), CurrentUser.email())
			.orElseThrow(() -> new NotFoundException("Session not found", "You are no longer invited to this session."));
		requireAllowedClient(session);
		return session;
	}

	private CandidateSession invitedSession(UUID sessionId) {
		return sessions.forCandidate(sessionId, CurrentUser.email())
			.orElseThrow(() -> new NotFoundException("Session not found", "You are not invited to this session."));
	}

	/**
	 * Secure Client exams refuse the web browser, and a Secure Client token only opens the session
	 * it was issued for.
	 */
	private static void requireAllowedClient(CandidateSession session) {
		if (CurrentUser.isSecureClient()) {
			if (!CurrentUser.clientSessionId().map(session.id()::equals).orElse(false)) {
				throw new NotFoundException("Session not found", "This Secure Client window was opened for another session.");
			}
		}
		else if (session.exam().securityLevel() == SecurityLevel.SECURE_CLIENT) {
			throw ProblemException.forbidden("Secure Client required",
					"This exam must be taken in the ProctorLab Secure Client. Open it from your list of exams.");
		}
	}

	/** The attempt is over, its exam has a coding task, and the hidden tests have not graded it yet. */
	private static boolean gradingPending(Attempt attempt, ExamSnapshot exam) {
		boolean over = attempt.getStatus() == AttemptStatus.SUBMITTED || attempt.getStatus() == AttemptStatus.TERMINATED;
		return over && attempt.getCodingPoints() == null && exam.items().stream().anyMatch(item -> item.content() instanceof Coding);
	}

	private AttemptView view(Attempt attempt, CandidateSession session) {
		ExamSnapshot exam = session.exam();
		boolean submitted = attempt.getStatus() == AttemptStatus.SUBMITTED || attempt.getStatus() == AttemptStatus.TERMINATED;
		boolean pending = gradingPending(attempt, exam);
		return new AttemptView(attempt.getId(), session.id(), session.title(), exam.title(), exam.description(),
				attempt.getStatus(), attempt.getStartedAt(), attempt.getDeadline(), clock.instant(),
				attempt.getSubmittedAt(), attempt.isAutoSubmitted(),
				exam.items().stream().sorted(Comparator.comparingInt(ExamSnapshot.Item::position)).map(Question::of).toList(),
				attempt.getAnswers(), submitted && !pending ? Objects.requireNonNullElse(attempt.getScore(), BigDecimal.ZERO) : null,
				attempt.getMaxScore(), pending);
	}

}
