package com.proctorlab.runner;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.runner.*}: the Docker Engine this runner drives, the registry images are pushed
 * to (as the Docker Engine reaches it), and how long a build and its smoke test may take.
 */
@ConfigurationProperties("proctorlab.runner")
public record RunnerProperties(String dockerHost, String dockerApiVersion, String registry, Duration buildTimeout,
		Duration smokeTestTimeout) {

	public RunnerProperties {
		dockerHost = dockerHost == null ? "unix:///var/run/docker.sock" : dockerHost;
		// Docker Engine 25 and later; Engine 29 refuses versions older than 1.44.
		dockerApiVersion = dockerApiVersion == null ? "1.44" : dockerApiVersion;
		registry = registry == null ? "localhost:5000" : registry;
		buildTimeout = buildTimeout == null ? Duration.ofMinutes(30) : buildTimeout;
		smokeTestTimeout = smokeTestTimeout == null ? Duration.ofMinutes(3) : smokeTestTimeout;
	}

}
