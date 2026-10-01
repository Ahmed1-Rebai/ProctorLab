package com.proctorlab.contracts;

import java.util.UUID;

/**
 * The time is up: pause the container (nothing can change any more), archive the workspace folder
 * under {@code key}, then remove the container and its network. Answered by WorkspaceFrozen. A null
 * {@code key} removes the workspace without archiving it (a pre-warmed workspace nobody used).
 */
public record FreezeWorkspace(UUID workspaceId, String institutionId, String key) implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
