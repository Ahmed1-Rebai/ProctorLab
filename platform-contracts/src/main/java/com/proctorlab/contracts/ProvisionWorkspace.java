package com.proctorlab.contracts;

import java.util.UUID;

/**
 * Start a workspace: a code-server container made from {@code image}, on a network of its own with
 * no way out, reachable by the gateway as {@code ws-<workspaceId>}. It is a light container (little
 * memory, a low CPU weight): the code a candidate runs executes in the shared pool (RunCode).
 * When {@code restoreKey} is set, the candidate's files are put back from that archive (the latest autosave)
 * instead of starting from the starter project: this is how a workspace that was lost is brought back.
 * Answered by WorkspaceReady, or WorkspaceFailed.
 */
public record ProvisionWorkspace(UUID workspaceId, String institutionId, String image, String restoreKey) implements RunnerCommand {

	/** A new workspace, from the starter project. */
	public ProvisionWorkspace(UUID workspaceId, String institutionId, String image) {
		this(workspaceId, institutionId, image, null);
	}

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
