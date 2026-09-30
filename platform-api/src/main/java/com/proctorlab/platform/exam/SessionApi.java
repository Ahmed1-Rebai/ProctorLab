package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;


/** JSON shapes of the session API (teacher side). */
public final class SessionApi {

	private SessionApi() {
	}

	public record SessionRequest(
			@Size(max = 200) @Nullable String title,
			@NotNull Instant startsAt,
			@NotNull Instant endsAt) {

		@JsonIgnore
		@AssertTrue(message = "must be after the start")
		public boolean isEndsAfterStart() {
			return startsAt == null || endsAt == null || endsAt.isAfter(startsAt);
		}

	}

	public record InviteRequest(@NotNull @Size(max = 2000) List<String> emails) {
	}

	/** What happened to each email: invited now, already on the list, or not an email address. */
	public record InviteResult(List<String> added, List<String> alreadyInvited, List<String> invalid) {
	}

	public record SessionSummary(UUID id, String title, Instant startsAt, Instant endsAt, String accessCode,
			SessionStatus status, int candidateCount) {

		static SessionSummary of(ExamSession session, Instant now) {
			return new SessionSummary(session.getId(), session.getTitle(), session.getStartsAt(),
					session.getEndsAt(), session.getAccessCode(), session.status(now),
					session.getCandidates().size());
		}

	}

	public record CandidateView(String email, Instant invitedAt) {
	}

	public record SessionDetails(UUID id, UUID examId, String examTitle, String title, Instant startsAt,
			Instant endsAt, String accessCode, SessionStatus status, int durationMinutes, int questionCount,
			BigDecimal maxScore, List<CandidateView> candidates) {

		static SessionDetails of(ExamSession session, Instant now) {
			ExamSnapshot exam = session.getExam();
			return new SessionDetails(session.getId(), session.getExamId(), exam.title(), session.getTitle(),
					session.getStartsAt(), session.getEndsAt(), session.getAccessCode(), session.status(now),
					exam.durationMinutes(), exam.items().size(), exam.maxScore(),
					session.getCandidates().stream()
						.map(candidate -> new CandidateView(candidate.getEmail(), candidate.getInvitedAt()))
						.toList());
		}

	}

	/** A session seen by one of its candidates; used by the attempt module. */
	public record CandidateSession(UUID id, String title, Instant startsAt, Instant endsAt, String accessCode,
			SessionStatus status, ExamSnapshot exam) {

		static CandidateSession of(ExamSession session, Instant now) {
			return new CandidateSession(session.getId(), session.getTitle(), session.getStartsAt(),
					session.getEndsAt(), session.getAccessCode(), session.status(now), session.getExam());
		}

	}

	/** Everyone expected in a session; used for results. */
	public record Roster(UUID id, String title, ExamSnapshot exam, List<String> candidateEmails) {
	}

}
