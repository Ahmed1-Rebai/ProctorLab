package com.proctorlab.runner;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.exception.ConflictException;
import com.github.dockerjava.api.exception.DockerClientException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Candidates' workspaces on the Docker Engine. Each is a code-server container on a network of its
 * own: an {@code internal} network, so it has no route out (no internet, no DNS), and no other
 * workspace on it. The gateway is attached to that network and reaches the container as
 * {@code ws-<id>}. The container is only an editor: little memory, a low CPU weight. Running the
 * code happens in the shared pool (see {@link SandboxRunner}).
 */
@Service
class DockerWorkspaces {

	/** Where every environment image keeps the candidate's project. */
	static final String FOLDER = "/home/coder/workspace";

	private static final Logger log = LoggerFactory.getLogger(DockerWorkspaces.class);

	private final DockerClient docker;

	private final RunnerProperties properties;

	DockerWorkspaces(DockerClient docker, RunnerProperties properties) {
		this.docker = docker;
		this.properties = properties;
	}

	static String containerName(UUID workspaceId) {
		return "ws-" + workspaceId;
	}

	static String networkName(UUID workspaceId) {
		return "pl-net-" + workspaceId;
	}

	/** Creates and starts the workspace, and waits for code-server to answer. Safe to repeat. */
	void start(UUID workspaceId, String image) throws InterruptedException {
		String name = containerName(workspaceId);
		String network = networkName(workspaceId);
		RunnerProperties.Workspace limits = properties.workspace();
		Map<String, String> labels = Map.of("proctorlab.role", "workspace", "proctorlab.workspace", workspaceId.toString());
		try {
			docker.createNetworkCmd().withName(network).withDriver("bridge").withInternal(true).withLabels(labels).exec();
		}
		catch (ConflictException exists) {
			// a repeated command
		}
		String id;
		try {
			id = docker.inspectContainerCmd(name).exec().getId();
		}
		catch (NotFoundException missing) {
			id = docker.createContainerCmd(image)
				.withName(name)
				.withLabels(labels)
				.withHostConfig(HostConfig.newHostConfig()
					.withNetworkMode(network)
					.withMemory(limits.memory().toBytes())
					.withMemorySwap(limits.memory().toBytes())
					.withMemoryReservation(limits.memoryReservation().toBytes())
					.withCpuShares(limits.cpuShares())
					.withNanoCPUs((long) (limits.cpus() * 1_000_000_000L))
					.withPidsLimit(limits.pids())
					.withCapDrop(Capability.ALL)
					.withSecurityOpts(List.of("no-new-privileges")))
				.exec().getId();
		}
		if (!Boolean.TRUE.equals(docker.inspectContainerCmd(id).exec().getState().getRunning())) {
			docker.startContainerCmd(id).exec();
		}
		attachGateway(network);
		waitUntilReady(id, limits);
		log.info("Workspace {} is ready ({} MB limit, CPU weight {})", workspaceId, limits.memory().toMegabytes(), limits.cpuShares());
	}

	/** The gateway reaches the workspace through their shared network. */
	private void attachGateway(String network) {
		String gateway = properties.gatewayContainer();
		if (gateway == null || gateway.isBlank()) {
			return;
		}
		try {
			boolean attached = docker.inspectNetworkCmd().withNetworkId(network).exec().getContainers().values().stream()
				.anyMatch(c -> gateway.equals(c.getName()));
			if (!attached) {
				docker.connectToNetworkCmd().withNetworkId(network).withContainerId(gateway).exec();
			}
		}
		catch (NotFoundException e) {
			log.warn("The gateway container '{}' was not found: this workspace cannot be reached through the gateway", gateway);
		}
	}

	private void waitUntilReady(String container, RunnerProperties.Workspace limits) throws InterruptedException {
		Instant deadline = Instant.now().plus(limits.startTimeout());
		while (exec(container, "curl", "-fsS", "http://127.0.0.1:8080/healthz") != 0) {
			if (Instant.now().isAfter(deadline)) {
				throw new DockerClientException("code-server did not answer within " + limits.startTimeout().toSeconds() + " s");
			}
			Thread.sleep(500);
		}
	}

	/** Exit code of a command run in the container (-1 when it could not run). Used for the readiness check, and by tests. */
	int exec(String container, String... command) throws InterruptedException {
		try {
			String id = docker.execCreateCmd(container).withCmd(command).withAttachStdout(true).withAttachStderr(true).exec().getId();
			docker.execStartCmd(id).exec(new ResultCallback.Adapter<Frame>()).awaitCompletion(10, TimeUnit.SECONDS);
			Long exit = docker.inspectExecCmd(id).exec().getExitCodeLong();
			return exit == null ? -1 : exit.intValue();
		}
		catch (DockerClientException | com.github.dockerjava.api.exception.DockerException e) {
			return -1;
		}
	}

	/** Stops everything inside the container at once, so nothing can change any more. */
	void pause(UUID workspaceId) {
		try {
			if (Boolean.TRUE.equals(docker.inspectContainerCmd(containerName(workspaceId)).exec().getState().getRunning())) {
				docker.pauseContainerCmd(containerName(workspaceId)).exec();
			}
		}
		catch (NotFoundException gone) {
			throw new DockerClientException("The workspace container is gone");
		}
	}

	/** The workspace folder as a tar stream (works on a running or a paused container). */
	InputStream tar(String container) {
		try {
			return docker.copyArchiveFromContainerCmd(container, FOLDER).exec();
		}
		catch (NotFoundException gone) {
			throw new DockerClientException("The workspace is not running.");
		}
	}

	/** The workspace folder as a tar file in a temporary location; at most {@code limit} bytes. */
	Path tarToFile(String container, long limit) throws IOException {
		Path file = Files.createTempFile("workspace-", ".tar");
		try (InputStream in = tar(container); OutputStream out = Files.newOutputStream(file)) {
			copyAtMost(in, out, limit);
			return file;
		}
		catch (IOException | RuntimeException e) {
			Files.deleteIfExists(file);
			throw e;
		}
	}

	/** The workspace folder compressed, in a temporary file; at most {@code limit} bytes before compression. */
	Path archive(UUID workspaceId, long limit) throws IOException {
		Path file = Files.createTempFile("workspace-", ".tar.gz");
		try (InputStream in = tar(containerName(workspaceId)); OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
			copyAtMost(in, out, limit);
			return file;
		}
		catch (IOException | RuntimeException e) {
			Files.deleteIfExists(file);
			throw e;
		}
	}

	private static void copyAtMost(InputStream in, OutputStream out, long limit) throws IOException {
		byte[] buffer = new byte[64 * 1024];
		long total = 0;
		int read;
		while ((read = in.read(buffer)) != -1) {
			total += read;
			if (total > limit) {
				throw new IOException("The workspace is bigger than " + limit / (1024 * 1024) + " MB. Delete generated files (build output, caches).");
			}
			out.write(buffer, 0, read);
		}
	}

	/** Removes the container and its network. Safe to repeat. */
	void remove(UUID workspaceId) {
		try {
			docker.removeContainerCmd(containerName(workspaceId)).withForce(true).withRemoveVolumes(true).exec();
		}
		catch (NotFoundException gone) {
			// nothing to remove
		}
		String network = networkName(workspaceId);
		String gateway = properties.gatewayContainer();
		try {
			if (gateway != null && !gateway.isBlank()) {
				try {
					docker.disconnectFromNetworkCmd().withNetworkId(network).withContainerId(gateway).withForce(true).exec();
				}
				catch (com.github.dockerjava.api.exception.DockerException notConnected) {
					// the gateway was not on it
				}
			}
			docker.removeNetworkCmd(network).exec();
		}
		catch (NotFoundException gone) {
			// nothing to remove
		}
	}

	/** Whether the container is there and not paused or stopped. */
	boolean isRunning(UUID workspaceId) {
		try {
			InspectContainerResponse.ContainerState state = docker.inspectContainerCmd(containerName(workspaceId)).exec().getState();
			return Boolean.TRUE.equals(state.getRunning()) && !Boolean.TRUE.equals(state.getPaused());
		}
		catch (NotFoundException gone) {
			return false;
		}
	}

}
