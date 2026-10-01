package com.proctorlab.contracts;

import java.util.UUID;

/** The workspace was paused, archived to {@code key} and removed. */
public record WorkspaceFrozen(UUID workspaceId, String institutionId, String key, long bytes) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
