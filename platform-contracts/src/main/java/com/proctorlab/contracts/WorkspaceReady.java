package com.proctorlab.contracts;

import java.util.UUID;

/** The workspace's code-server answers. */
public record WorkspaceReady(UUID workspaceId, String institutionId) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
