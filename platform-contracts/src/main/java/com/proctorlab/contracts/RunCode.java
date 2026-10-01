package com.proctorlab.contracts;

import java.util.UUID;

/**
 * Run a candidate's code in the shared pool: a short-lived sandbox made from {@code image}, filled
 * with a copy of the workspace folder, with no network and its own CPU and memory limits. It takes
 * a slot of the pool while it runs; commands wait in the queue when every slot is busy. Answered by
 * RunStarted, then RunFinished.
 */
public record RunCode(UUID runId, UUID workspaceId, String institutionId, String image, RunKind kind, int timeoutSeconds)
		implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.RUN;
	}

}
