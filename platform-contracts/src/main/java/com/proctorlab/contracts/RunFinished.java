package com.proctorlab.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * A run is over. {@code exitCode} is the script's (null when it never started), {@code output} the
 * start of what it printed (cut at the limit, then {@code truncated}), and {@code error} says why it
 * could not run at all, or that it was stopped.
 */
public record RunFinished(UUID runId, String institutionId, Outcome outcome, Integer exitCode, String output, boolean truncated,
		Instant finishedAt, String error) implements RunnerEvent {

	public enum Outcome {

		/** The script ran and exited with 0. */
		SUCCEEDED,
		/** The script ran and exited with another code (a failing test, a compile error, a crash). */
		FAILED,
		/** It was stopped at the time limit. */
		TIMED_OUT,
		/** It was stopped for using more memory than allowed. */
		OUT_OF_MEMORY,
		/** The runner could not start it. */
		ERROR

	}

	@Override
	public String route() {
		return Messaging.RUN;
	}

}
