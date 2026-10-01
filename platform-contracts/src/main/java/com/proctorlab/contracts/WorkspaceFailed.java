package com.proctorlab.contracts;

import java.util.UUID;

/** A workspace command could not be carried out ({@code command} names it). */
public record WorkspaceFailed(UUID workspaceId, String institutionId, String command, String error) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.WORKSPACE;
	}

}
