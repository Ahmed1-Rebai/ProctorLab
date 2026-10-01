package com.proctorlab.platform.grading;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.attempt.AttemptApi.CandidateStatus;

/** JSON shapes of the grading API (teachers). */
public final class GradingApi {

	private GradingApi() {
	}

	public enum GradingKind {

		/** A candidate's final workspace. */
		ATTEMPT,
		/** The teacher's reference solution, before the exam. */
		REFERENCE

	}

	public enum GradingStatus {

		/** Waiting for a slot of the pool, or running in it. */
		QUEUED,
		GRADED,
		/** The runner could not grade (the work is not judged: grade again). */
		ERROR

	}

	public enum TestStatus {

		PASSED, FAILED, ERROR, SKIPPED

	}

	public record TestView(String name, @Nullable String suite, TestStatus status, @Nullable String message, @Nullable Double seconds) {
	}

	public record GradingView(UUID id, GradingKind kind, GradingStatus status, @Nullable Integer passed, @Nullable Integer total,
			@Nullable BigDecimal points, @Nullable BigDecimal maxPoints, @Nullable String error, String log, Instant queuedAt,
			@Nullable Instant finishedAt, List<TestView> tests) {
	}

	/** The latest check of a coding task's hidden tests against its solution; {@code current} when they have not changed since. */
	public record ReferenceCheckView(boolean current, @Nullable GradingView grading) {
	}

	public enum FileChange {

		ADDED, MODIFIED, UNCHANGED,
		/** In the starter project, not in the candidate's final files. */
		DELETED

	}

	public record ReviewFile(String path, FileChange change, String content, @Nullable String starter) {
	}

	/** A candidate's work as a teacher reviews it: the grading, and the final files against the starter project. */
	public record Review(UUID attemptId, String email, @Nullable String name, CandidateStatus status, @Nullable Instant submittedAt,
			@Nullable BigDecimal score, BigDecimal maxScore, @Nullable GradingView grading, boolean filesAvailable, List<ReviewFile> files) {
	}

	public record GradebookRow(@Nullable UUID attemptId, String email, @Nullable String name, CandidateStatus status,
			@Nullable Instant submittedAt, boolean autoSubmitted, @Nullable BigDecimal choicePoints, @Nullable BigDecimal codingPoints,
			@Nullable BigDecimal score, BigDecimal maxScore, @Nullable Integer testsPassed, @Nullable Integer testsTotal,
			@Nullable GradingStatus grading) {
	}

	/** {@code coding}: the exam has a coding task, so tests and gradings are meaningful. */
	public record Gradebook(boolean coding, List<GradebookRow> rows, @Nullable BigDecimal average, int graded, int pending) {
	}

	/** How many gradings a rejudge queued. */
	public record RejudgeView(int queued) {
	}

}
