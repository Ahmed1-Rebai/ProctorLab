package com.proctorlab.runner;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * {@code proctorlab.runner.*}: the Docker Engine this runner drives, the registry images are pushed
 * to (as the Docker Engine reaches it), how long a build and its smoke test may take, and the
 * resources candidates get: a light workspace each, and a shared pool for running code.
 */
@ConfigurationProperties("proctorlab.runner")
public record RunnerProperties(String dockerHost, String dockerApiVersion, String registry, Duration buildTimeout,
		Duration smokeTestTimeout, String gatewayContainer, Workspace workspace, Pool pool, Storage storage) {

	public RunnerProperties {
		dockerHost = dockerHost == null ? "unix:///var/run/docker.sock" : dockerHost;
		// Docker Engine 25 and later; Engine 29 refuses versions older than 1.44.
		dockerApiVersion = dockerApiVersion == null ? "1.44" : dockerApiVersion;
		registry = registry == null ? "localhost:5000" : registry;
		buildTimeout = buildTimeout == null ? Duration.ofMinutes(30) : buildTimeout;
		smokeTestTimeout = smokeTestTimeout == null ? Duration.ofMinutes(3) : smokeTestTimeout;
		workspace = workspace == null ? new Workspace(null, null, null, null, null, null, null) : workspace;
		pool = pool == null ? new Pool(null, null, null, null, null, null, null) : pool;
		storage = storage == null ? new Storage(null, null, null, null, null) : storage;
	}

	/**
	 * A candidate's IDE: a container that only edits files. Its memory is a ceiling, not a
	 * reservation, and its CPU weight is low, so what it does not use is available to the others
	 * and the pool's runs win when the machine is busy.
	 */
	public record Workspace(DataSize memory, DataSize memoryReservation, Integer cpuShares, Double cpus, Long pids,
			Duration startTimeout, DataSize maxArchive) {

		public Workspace {
			memory = memory == null ? DataSize.ofMegabytes(1536) : memory;
			memoryReservation = memoryReservation == null ? DataSize.ofMegabytes(384) : memoryReservation;
			cpuShares = cpuShares == null ? 128 : cpuShares;
			cpus = cpus == null ? 1.0 : cpus;
			pids = pids == null ? 512L : pids;
			startTimeout = startTimeout == null ? Duration.ofSeconds(90) : startTimeout;
			maxArchive = maxArchive == null ? DataSize.ofMegabytes(100) : maxArchive;
		}

	}

	/**
	 * The shared pool: {@code slots} sandboxes run at the same time, each with its own limits; other
	 * runs wait in the queue. {@code workspaceSize} is the RAM disk the candidate's files are copied
	 * to for the run.
	 */
	public record Pool(Integer slots, Double cpus, DataSize memory, Long pids, DataSize workspaceSize, DataSize maxOutput,
			DataSize maxInput) {

		public Pool {
			slots = slots == null ? 4 : slots;
			cpus = cpus == null ? 1.0 : cpus;
			memory = memory == null ? DataSize.ofGigabytes(1) : memory;
			pids = pids == null ? 512L : pids;
			workspaceSize = workspaceSize == null ? DataSize.ofMegabytes(256) : workspaceSize;
			maxOutput = maxOutput == null ? DataSize.ofKilobytes(64) : maxOutput;
			maxInput = maxInput == null ? DataSize.ofMegabytes(64) : maxInput;
		}

	}

	/** The S3 API where workspace archives are stored, as this runner reaches it. */
	public record Storage(URI endpoint, String region, String accessKey, String secretKey, String bucket) {

		public Storage {
			endpoint = endpoint == null ? URI.create("http://localhost:9000") : endpoint;
			region = region == null ? "us-east-1" : region;
			accessKey = accessKey == null ? "proctorlab" : accessKey;
			secretKey = secretKey == null ? "proctorlab-secret" : secretKey;
			bucket = bucket == null ? "proctorlab" : bucket;
		}

	}

}
