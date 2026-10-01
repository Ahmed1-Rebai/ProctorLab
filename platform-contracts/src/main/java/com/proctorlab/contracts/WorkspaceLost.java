package com.proctorlab.contracts;

import java.util.UUID;

/**
 * A workspace container stopped or disappeared without being asked to (the machine ran out of memory, the process
 * died, someone removed it). The API decides what to do: usually, start it again from the latest autosave.
 */
public record WorkspaceLost(UUID workspaceId, String institutionId, String reason) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
