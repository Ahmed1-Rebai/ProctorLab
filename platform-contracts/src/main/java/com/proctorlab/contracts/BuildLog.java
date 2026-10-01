package com.proctorlab.contracts;

import java.util.List;
import java.util.UUID;

/** Lines of a build's output, sent in order while it runs. */
public record BuildLog(UUID buildId, String institutionId, List<String> lines) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.BUILD;
	}

}
