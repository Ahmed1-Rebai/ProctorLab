package com.proctorlab.contracts;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A grading is over. {@code tests} are the tests that ran (empty when the project did not build);
 * {@code log} is the end of the test tool's output. {@code outcome} is SUCCEEDED when the grading
 * script ran to its end, whatever the tests said; the others say why it could not.
 */
public record GradeFinished(UUID gradeId, String institutionId, RunFinished.Outcome outcome, List<TestResult> tests, String log,
		Instant finishedAt, String error) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.GRADE;
	}

}
