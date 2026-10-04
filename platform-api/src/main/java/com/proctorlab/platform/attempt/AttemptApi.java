package com.proctorlab.platform.attempt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.exam.MultipleChoice;
import com.proctorlab.platform.exam.SecurityLevel;
import com.proctorlab.platform.exam.SessionStatus;

/** JSON shapes of the attempt API. Questions sent to candidates never include the answer key. */
public final class AttemptApi {

	private AttemptApi() {
	}

	public record StartRequest(@NotBlank @Size(max = 20) String accessCode) {
	}

	public record AnswerRequest(@NotNull @Size(max = 10) List<@NotBlank @Size(max = 20) String> selected) {
	}

	/** A session the signed-in candidate is invited to, with their attempt if they started one. */
	public record MySession(UUID sessionId, String title, String examTitle, Instant startsAt, Instant endsAt,
			int durationMinutes, int questionCount, SecurityLevel securityLevel, SessionStatus sessionStatus,
			@Nullable UUID attemptId,
			@Nullable AttemptStatus attemptStatus, @Nullable Instant deadline, @Nullable BigDecimal score, BigDecimal maxScore,
			boolean gradingPending) {
	}

	public record Choice(String id, String text) {
	}

	public enum QuestionKind {

		/** Select the right option(s). */
		MCQ,
		/** Work in a workspace: no options, no answer to save. */
		CODING

	}

	/** {@code hasImage}: the question shows a picture, read from {@code /api/attempts/{id}/questions/{itemId}/image}. */
	public record Question(UUID id, int position, BigDecimal points, QuestionKind kind, String prompt, boolean multipleAnswers,
			List<Choice> options, boolean hasImage) {

		static Question of(ExamSnapshot.Item item) {
			return switch (item.content()) {
				case MultipleChoice mcq -> new Question(item.id(), item.position(), item.points(), QuestionKind.MCQ, mcq.prompt(),
						mcq.multipleAnswers(), mcq.options().stream().map(o -> new Choice(o.id(), o.text())).toList(), mcq.imageId() != null);
				case Coding coding -> new Question(item.id(), item.position(), item.points(), QuestionKind.CODING, coding.prompt(),
						false, List.of(), coding.imageId() != null);
			};
		}

	}

	public record AttemptView(UUID id, UUID sessionId, String title, String examTitle, @Nullable String instructions,
			AttemptStatus status, @Nullable Instant startedAt, @Nullable Instant deadline, Instant serverTime, @Nullable Instant submittedAt,
			boolean autoSubmitted, List<Question> questions, Map<UUID, List<String>> answers, @Nullable BigDecimal score,
			BigDecimal maxScore, boolean gradingPending) {
	}

	public enum CandidateStatus {

		NOT_STARTED, CHECKING_IN, IN_PROGRESS, SUBMITTED, TERMINATED

	}

	public record ResultRow(@Nullable UUID attemptId, String email, @Nullable String name, CandidateStatus status, @Nullable Instant startedAt,
			@Nullable Instant submittedAt, boolean autoSubmitted, @Nullable BigDecimal score, BigDecimal maxScore,
			@Nullable BigDecimal codingPoints, boolean gradingPending) {
	}

}
