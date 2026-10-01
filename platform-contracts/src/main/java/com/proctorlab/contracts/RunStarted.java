package com.proctorlab.contracts;

import java.time.Instant;
import java.util.UUID;

/** A slot of the pool took the run: its sandbox is starting. */
public record RunStarted(UUID runId, String institutionId, Instant startedAt) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.RUN;
	}

}
