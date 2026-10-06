package com.proctorlab.platform.verification;

import java.util.ArrayList;
import java.util.List;

/** What the checks answer: a status, and for each problem what to do about it, with where it is in the photo. */
public final class Verdicts {

	private Verdicts() {
	}

	public enum Status {

		/** Nothing to fix. */
		PASSED,
		/** Something to fix: take the photo again as the issues say. */
		FAILED,
		/** Not sure either way: a proctor looks at it. */
		REVIEW;

		/** The worse of two statuses (FAILED, then REVIEW, then PASSED). */
		Status and(Status other) {
			if (this == FAILED || other == FAILED) {
				return FAILED;
			}
			return this == REVIEW || other == REVIEW ? REVIEW : PASSED;
		}

	}

	/** A box in the photo, as fractions of its width and height (0 to 1), so that any display size can draw it. */
	public record Box(String label, double x, double y, double width, double height, double score) {
	}

	/** One problem: a stable code (for the UI and the tests), what to do in plain words, and where. */
	public record Issue(String code, Status status, String message, List<Box> boxes) {

		static Issue of(String code, Status status, String message) {
			return new Issue(code, status, message, List.of());
		}

	}

	/** The verdict of one check. {@code score} is the face similarity where faces are compared. */
	public record Verdict(Status status, List<Issue> issues, Double score) {

		static Verdict of(List<Issue> issues, Double score) {
			Status status = Status.PASSED;
			for (Issue issue : issues) {
				status = status.and(issue.status());
			}
			return new Verdict(status, List.copyOf(issues), score);
		}

	}

	/** Collects issues while checking. */
	static final class Issues {

		private final List<Issue> list = new ArrayList<>();

		Issues add(String code, Status status, String message) {
			list.add(Issue.of(code, status, message));
			return this;
		}

		Issues add(Issue issue) {
			list.add(issue);
			return this;
		}

		boolean failed() {
			return list.stream().anyMatch(i -> i.status() == Status.FAILED);
		}

		List<Issue> list() {
			return list;
		}

	}

}
