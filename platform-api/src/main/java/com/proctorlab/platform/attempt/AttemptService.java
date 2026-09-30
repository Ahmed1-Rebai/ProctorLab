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
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.exam.MultipleChoice;
import com.proctorlab.platform.exam.SessionApi.CandidateSession;
import com.proctorlab.platform.exam.SessionApi.Roster;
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
	record Started(AttemptView attempt, boolean created) {
	}

	private final AttemptRepository attempts;

	private final ExamSessionService sessions;

	private final UserDirectory users;

	private final Clock clock;

	AttemptService(AttemptRepository attempts, ExamSessionService sessions, UserDirectory users, Clock clock) {
		this.attempts = attempts;
		this.sessions = sessions;
		this.users = users;
		this.clock = clock;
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
			return new MySession(session.id(), session.title(), exam.title(), session.startsAt(), session.endsAt(),
					exam.durationMinutes(), exam.items().size(), session.status(),
					attempt == null ? null : attempt.getId(), attempt == null ? null : attempt.getStatus(),
					attempt == null ? null : attempt.getDeadline(), attempt == null ? null : attempt.getScore(),
					exam.maxScore());
		}).toList();
	}

	public Started start(UUID sessionId, String accessCode) {
		CandidateSession session = sessions.forCandidate(sessionId, CurrentUser.email())
			.orElseThrow(() -> new NotFoundException("Session not found", "You are not invited to this session."));
		var existing = attempts.findBySessionIdAndCandidateId(sessionId, CurrentUser.id());
		if (existing.isPresent()) {
			Attempt attempt = existing.get();
			finishIfExpired(attempt, session.exam());
			if (attempt.getStatus() == AttemptStatus.SUBMITTED) {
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
		Instant now = clock.instant();
		Instant byDuration = now.plusSeconds(60L * session.exam().durationMinutes());
		Instant deadline = byDuration.isBefore(session.endsAt()) ? byDuration : session.endsAt();
		Attempt attempt = new Attempt(sessionId, CurrentUser.id(), now, deadline, session.exam().maxScore());
		try {
			attempts.saveAndFlush(attempt);
		}
		catch (DataIntegrityViolationException alreadyStarted) {
			// Two start requests at once: the other one won, continue with its attempt.
			attempt = attempts.findBySessionIdAndCandidateId(sessionId, CurrentUser.id()).orElseThrow();
			return new Started(view(attempt, session), false);
		}
		return new Started(view(attempt, session), true);
	}

	public AttemptView view(UUID attemptId) {
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		finishIfExpired(attempt, session.exam());
		return view(attempt, session);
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
		}
		attempt.answer(itemId, chosen.stream().sorted().toList(), clock.instant());
	}

	public AttemptView submit(UUID attemptId) {
		Attempt attempt = own(attemptId);
		CandidateSession session = sessionOf(attempt);
		refuseIfClosed(attempt, session.exam());
		attempt.submit(Grader.grade(session.exam(), attempt.getAnswers()), clock.instant(), false);
		return view(attempt, session);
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
			rows.add(row(email, attempt, attempt == null ? null : people.get(attempt.getCandidateId()), maxScore));
		}
		byEmail.forEach((email, attempt) -> rows.add(row(email, attempt, people.get(attempt.getCandidateId()), maxScore)));
		rows.sort(Comparator.comparing(ResultRow::email));
		return rows;
	}

	private static ResultRow row(String email, Attempt attempt, UserAccount person, BigDecimal maxScore) {
		if (attempt == null) {
			return new ResultRow(email, null, CandidateStatus.NOT_STARTED, null, null, false, null, maxScore);
		}
		CandidateStatus status = attempt.getStatus() == AttemptStatus.SUBMITTED ? CandidateStatus.SUBMITTED
				: CandidateStatus.IN_PROGRESS;
		return new ResultRow(email, person == null ? null : person.getDisplayName(), status, attempt.getStartedAt(),
				attempt.getSubmittedAt(), attempt.isAutoSubmitted(), attempt.getScore(), attempt.getMaxScore());
	}

	private void refuseIfClosed(Attempt attempt, ExamSnapshot exam) {
		if (finishIfExpired(attempt, exam)) {
			throw ProblemException.conflict("Time is up",
					"The deadline has passed. Your saved answers were submitted automatically.");
		}
		if (attempt.getStatus() == AttemptStatus.SUBMITTED) {
			throw ProblemException.conflict("Already submitted", "This exam has been submitted; answers can no longer change.");
		}
	}

	/** Submits an attempt whose deadline has passed, with the answers saved before it. */
	private boolean finishIfExpired(Attempt attempt, ExamSnapshot exam) {
		if (attempt.isExpired(clock.instant())) {
			attempt.submit(Grader.grade(exam, attempt.getAnswers()), attempt.getDeadline(), true);
			return true;
		}
		return false;
	}

	private Attempt own(UUID attemptId) {
		return attempts.findById(attemptId)
			.filter(attempt -> attempt.getCandidateId().equals(CurrentUser.id()))
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + " is yours."));
	}

	private CandidateSession sessionOf(Attempt attempt) {
		return sessions.forCandidate(attempt.getSessionId(), CurrentUser.email())
			.orElseThrow(() -> new NotFoundException("Session not found", "You are no longer invited to this session."));
	}

	private AttemptView view(Attempt attempt, CandidateSession session) {
		ExamSnapshot exam = session.exam();
		boolean submitted = attempt.getStatus() == AttemptStatus.SUBMITTED;
		return new AttemptView(attempt.getId(), session.id(), session.title(), exam.title(), exam.description(),
				attempt.getStatus(), attempt.getStartedAt(), attempt.getDeadline(), clock.instant(),
				attempt.getSubmittedAt(), attempt.isAutoSubmitted(),
				exam.items().stream().sorted(Comparator.comparingInt(ExamSnapshot.Item::position)).map(Question::of).toList(),
				attempt.getAnswers(), submitted ? Objects.requireNonNullElse(attempt.getScore(), BigDecimal.ZERO) : null,
				attempt.getMaxScore());
	}

}
