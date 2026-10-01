package com.proctorlab.platform.environment;

import java.util.Map;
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

	/**
	 * The starter project of the environment: the template's files, with the teacher's versions of the
	 * editable ones. Path inside the workspace to content; empty when there is no such environment here.
	 */
	public Map<String, String> starterFiles(UUID environmentId) {
		return environments.findById(environmentId).map(environment -> {
			Map<String, String> files = new java.util.TreeMap<>(TemplateFiles.starter(environment.getTemplate()));
			files.putAll(environment.getFiles());
			return files;
		}).orElse(Map.of());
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
