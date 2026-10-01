package com.proctorlab.platform.environment;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may ask about environments: whether one is built, and the image to start. */
@Service
@Transactional(readOnly = true)
public class EnvironmentCatalog {

	/** An environment of the current institution with a successful build: {@code image} is that build's reference. */
	public record BuiltEnvironment(UUID id, String name, String image) {
	}

	private final EnvironmentRepository environments;

	private final JdbcClient jdbc;

	EnvironmentCatalog(EnvironmentRepository environments, JdbcClient jdbc) {
		this.environments = environments;
		this.jdbc = jdbc;
	}

	/** The environment (it must belong to the current institution) and its latest successful build. */
	public Optional<BuiltEnvironment> latestBuilt(UUID environmentId) {
		return environments.findById(environmentId).flatMap(environment -> jdbc.sql("""
				select image from environment_builds
				where environment_id = :id and status = 'SUCCEEDED'
				order by number desc limit 1
				""")
			.param("id", environmentId).query(String.class).optional()
			.map(image -> new BuiltEnvironment(environment.getId(), environment.getName(), image)));
	}

}
