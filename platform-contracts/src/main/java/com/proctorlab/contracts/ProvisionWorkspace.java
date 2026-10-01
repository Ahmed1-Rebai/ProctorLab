package com.proctorlab.contracts;

import java.util.UUID;

/**
 * Start a workspace: a code-server container made from {@code image}, on a network of its own with
 * no way out, reachable by the gateway as {@code ws-<workspaceId>}. It is a light container (little
 * memory, a low CPU weight): the code a candidate runs executes in the shared pool (RunCode).
 * Answered by WorkspaceReady, or WorkspaceFailed.
 */
public record ProvisionWorkspace(UUID workspaceId, String institutionId, String image) implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
