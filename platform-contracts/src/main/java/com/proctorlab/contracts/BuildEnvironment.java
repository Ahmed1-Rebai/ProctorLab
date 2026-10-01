package com.proctorlab.contracts;

import java.util.Map;
import java.util.UUID;

/**
 * Build an environment's image from its template and the teacher's files, test it, and push it as
 * {@code image} (repository and tag, without the registry). Answered by EnvironmentBuilt.
 */
public record BuildEnvironment(UUID buildId, UUID environmentId, String institutionId, Template template,
		Map<String, String> files, String image) implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.BUILD;
	}

}
