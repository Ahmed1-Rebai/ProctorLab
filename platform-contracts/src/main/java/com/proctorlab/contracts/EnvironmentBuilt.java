package com.proctorlab.contracts;

import java.util.List;
import java.util.UUID;

/**
 * A build finished. When it succeeded, {@code image} is the full reference in the registry
 * (registry/repository:tag) and {@code digest} identifies the exact image; {@code checks} lists the
 * smoke tests it passed. When it failed, {@code error} says why.
 */
public record EnvironmentBuilt(UUID buildId, String institutionId, boolean succeeded, String image, String digest,
		List<String> checks, String error) implements RunnerEvent {

	@Override
	public String route() {
		return Messaging.BUILD;
	}

}
