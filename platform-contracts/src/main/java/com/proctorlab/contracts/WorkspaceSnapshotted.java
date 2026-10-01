package com.proctorlab.contracts;

import java.util.UUID;

/** The workspace folder was archived to {@code key} ({@code bytes} long). */
public record WorkspaceSnapshotted(UUID workspaceId, String institutionId, String key, long bytes) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
