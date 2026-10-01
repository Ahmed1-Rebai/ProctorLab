package com.proctorlab.contracts;

import java.util.UUID;

/** Archive the workspace folder to the object storage under {@code key}, while the container keeps running (autosave). */
public record SnapshotWorkspace(UUID workspaceId, String institutionId, String key) implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
