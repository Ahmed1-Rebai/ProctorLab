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
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Network;
import com.github.dockerjava.api.model.Volume;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;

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

	/** Workspaces the runner itself is removing: their containers' end is not a loss. Until when. */
	private final java.util.concurrent.ConcurrentHashMap<UUID, Instant> removals = new java.util.concurrent.ConcurrentHashMap<>();

	/** Workspaces seen without a container, and since when. */
	private final java.util.concurrent.ConcurrentHashMap<UUID, Instant> leftoverSince = new java.util.concurrent.ConcurrentHashMap<>();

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

	/** The RAM disk that holds the project: a volume (not a plain tmpfs), so that its files can be archived. */
	static String volumeName(UUID workspaceId) {
		return "pl-ws-" + workspaceId;
	}

	private static String options(DataSize size) {
		return "rw,nosuid,nodev,exec,size=" + size.toMegabytes() + "m,uid=1000,gid=1000,mode=0755";
	}

	/**
	 * Makes sure the image is in the Docker Engine, pulling it from the registry when it is not (an image removed by
	 * a cleanup, or built by another runner). Concurrent callers for the same image wait for one pull.
	 */
	void ensureImage(String image) throws InterruptedException {
		try {
			docker.inspectImageCmd(image).exec();
			return;
		}
		catch (NotFoundException missing) {
			// pulled below
		}
		synchronized (pulls.computeIfAbsent(image, key -> new Object())) {
			try {
				docker.inspectImageCmd(image).exec();
				return;
			}
			catch (NotFoundException missing) {
				log.info("Image {} is not on this machine: pulling it from the registry", image);
			}
			try {
				docker.pullImageCmd(image).start().awaitCompletion(properties.buildTimeout().toSeconds(), TimeUnit.SECONDS);
				docker.inspectImageCmd(image).exec();
			}
			catch (NotFoundException | DockerClientException e) {
				throw new DockerClientException("The image " + image + " is not on this machine and could not be pulled from the registry: " + e.getMessage(), e);
			}
		}
	}

	private final java.util.concurrent.ConcurrentHashMap<String, Object> pulls = new java.util.concurrent.ConcurrentHashMap<>();

	/** The runner is about to remove this workspace (or to replace its container): that is not a loss to report. */
	void expectRemoval(UUID workspaceId) {
		removals.put(workspaceId, Instant.now().plusSeconds(30));
		removals.values().removeIf(until -> until.isBefore(Instant.now()));
	}

	boolean removalExpected(UUID workspaceId) {
		Instant until = removals.get(workspaceId);
		return until != null && until.isAfter(Instant.now());
	}

	/** Creates and starts the workspace, and waits for code-server to answer. Safe to repeat. */
	void start(UUID workspaceId, String image) throws InterruptedException {
		start(workspaceId, image, null, null);
	}

	/**
	 * Creates and starts the workspace. With {@code restore} (an autosave, as a gzipped tar) the candidate's files are put
	 * back instead of the starter project, in a new container: whatever was left of the lost one is removed first.
	 */
	void start(UUID workspaceId, String image, String institutionId, Path restore) throws InterruptedException {
		String name = containerName(workspaceId);
		String network = networkName(workspaceId);
		RunnerProperties.Workspace limits = properties.workspace();
		Map<String, String> labels = new java.util.HashMap<>(Map.of("proctorlab.role", "workspace", "proctorlab.workspace", workspaceId.toString()));
		if (institutionId != null) {
			labels.put("proctorlab.institution", institutionId);
		}
		if (restore != null) {
			// A stopped container's RAM disk is empty: only a new container, filled from the autosave, is of any use.
			expectRemoval(workspaceId);
			removeContainer(workspaceId);
		}
		ensureImage(image);
		createNetwork(network, labels);
		String id;
		try {
			id = docker.inspectContainerCmd(name).exec().getId();
		}
		catch (NotFoundException missing) {
			String volume = volumeName(workspaceId);
			try {
				// Empty at first: the image's start script puts the starter project in it.
				docker.createVolumeCmd().withName(volume).withDriver("local").withLabels(labels).withDriverOpts(Map.of("type", "tmpfs", "device", "tmpfs",
						"o", "size=" + limits.projectSize().toMegabytes() + "m,uid=1000,gid=1000,mode=0755")).exec();
			}
			catch (ConflictException exists) {
				// a repeated command
			}
			id = docker.createContainerCmd(image)
				.withName(name)
				.withLabels(labels)
				.withEnv(environment(restore != null))
				.withHostConfig(HostConfig.newHostConfig()
					.withNetworkMode(network)
					// Read-only: the only places to write are these RAM disks, and each has a size limit.
					.withReadonlyRootfs(true)
					.withBinds(new Bind(volume, new Volume(FOLDER)))
					.withTmpFs(Map.of("/tmp", "rw,nosuid,nodev,exec,size=" + limits.tmpSize().toMegabytes() + "m,mode=1777",
							"/home/coder/.ide", options(limits.ideDataSize())))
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
		if (restore != null) {
			restoreFiles(id, restore);
		}
		attachGateway(network);
		waitUntilReady(id, limits);
		if (restore != null) {
			// An image from before the start script waited for the marker keeps it: it would end up in the next archive.
			exec(id, "rm", "-f", FOLDER + "/" + ArchiveRestore.MARKER);
		}
		log.info("Workspace {} is ready ({} MB limit, CPU weight {})", workspaceId, limits.memory().toMegabytes(), limits.cpuShares());
	}

	private static List<String> environment(boolean restoring) {
		List<String> env = new java.util.ArrayList<>(List.of("PROCTORLAB_IDE_DATA=/home/coder/.ide", "XDG_CACHE_HOME=/tmp/.cache", "npm_config_cache=/tmp/.npm"));
		if (restoring) {
			env.add("PROCTORLAB_RESTORE=1");
		}
		return env;
	}

	/**
	 * Puts the autosave's files in the project of the container (a RAM disk that only exists while it runs, so after it started;
	 * the image's start script waits for the files before it does anything else).
	 */
	private void restoreFiles(String container, Path autosave) {
		Path content = null;
		try {
			content = ArchiveRestore.contentOf(autosave);
			try (InputStream tar = Files.newInputStream(content)) {
				docker.copyArchiveToContainerCmd(container).withRemotePath(FOLDER).withTarInputStream(tar).withCopyUIDGID(true).exec();
			}
		}
		catch (IOException e) {
			throw new DockerClientException("The autosave could not be restored: " + e.getMessage(), e);
		}
		finally {
			if (content != null) {
				try {
					Files.deleteIfExists(content);
				}
				catch (IOException ignored) {
					// a temporary file
				}
			}
		}
	}

	/**
	 * An internal network (no way out) of its own for this workspace and the gateway: a /29 chosen at random in the
	 * configured pool. Docker refuses a subnet that overlaps another network, and then another is tried.
	 */
	private void createNetwork(String network, Map<String, String> labels) {
		RuntimeException last = null;
		for (int attempt = 0; attempt < 40; attempt++) {
			try {
				docker.createNetworkCmd().withName(network).withDriver("bridge").withInternal(true).withLabels(labels)
					.withIpam(new Network.Ipam().withConfig(new Network.Ipam.Config().withSubnet(randomSubnet(properties.workspace().networkPool()))))
					.exec();
				return;
			}
			catch (ConflictException exists) {
				// a repeated command, or the same name: it exists
				return;
			}
			catch (DockerException overlapping) {
				if (overlapping.getMessage() == null || !overlapping.getMessage().contains("overlap")) {
					throw overlapping;
				}
				last = overlapping;
			}
		}
		throw new IllegalStateException("No free subnet in " + properties.workspace().networkPool(), last);
	}

	/** A random /29 inside the pool (a CIDR such as 10.213.0.0/16). */
	static String randomSubnet(String pool) {
		String[] parts = pool.split("/");
		int prefix = Integer.parseInt(parts[1]);
		if (prefix > 29) {
			throw new IllegalArgumentException("The network pool must be larger than a /29: " + pool);
		}
		long base = 0;
		for (String octet : parts[0].split("\\.")) {
			base = (base << 8) | Integer.parseInt(octet);
		}
		long count = 1L << (29 - prefix);
		long address = (base & ~((1L << (32 - prefix)) - 1)) + java.util.concurrent.ThreadLocalRandom.current().nextLong(count) * 8;
		return (address >> 24 & 255) + "." + (address >> 16 & 255) + "." + (address >> 8 & 255) + "." + (address & 255) + "/29";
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

	/**
	 * Attaches the gateway to every workspace network it is not on. A gateway that was restarted or replaced starts with
	 * its own network only, so without this every running workspace would stay unreachable until it was provisioned again.
	 * Returns how many networks it attached.
	 */
	int reconnectGateway() {
		String gateway = properties.gatewayContainer();
		if (gateway == null || gateway.isBlank()) {
			return 0;
		}
		java.util.Set<String> attached;
		try {
			attached = docker.inspectContainerCmd(gateway).exec().getNetworkSettings().getNetworks().keySet();
		}
		catch (NotFoundException missing) {
			return 0;
		}
		int connected = 0;
		for (Network network : docker.listNetworksCmd().withFilter("label", List.of("proctorlab.role=workspace")).exec()) {
			if (attached.contains(network.getName())) {
				continue;
			}
			try {
				docker.connectToNetworkCmd().withNetworkId(network.getId()).withContainerId(gateway).exec();
				connected++;
			}
			catch (NotFoundException | ConflictException gone) {
				// the workspace was just removed, or the gateway is already on it
			}
			catch (DockerException failed) {
				log.warn("Could not attach the gateway to {}: {}", network.getName(), failed.getMessage());
			}
		}
		if (connected > 0) {
			log.info("The gateway was attached again to {} workspace networks", connected);
		}
		return connected;
	}

	/**
	 * Removes what a workspace left behind when its container is gone for good (its network, its project volume): a lost
	 * workspace that was not restored, one removed by hand. A workspace being restored has no container for a few seconds, so
	 * a leftover is only removed once it has been without a container for {@code grace}. Returns how many workspaces it cleaned up.
	 */
	int sweepLeftovers(java.time.Duration grace) {
		java.util.Set<UUID> withContainer = new java.util.HashSet<>();
		for (com.github.dockerjava.api.model.Container container : docker.listContainersCmd().withShowAll(true)
				.withLabelFilter(List.of("proctorlab.role=workspace")).exec()) {
			withContainer.add(UUID.fromString(container.getLabels().get("proctorlab.workspace")));
		}
		java.util.Set<UUID> leftovers = new java.util.HashSet<>();
		for (Network network : docker.listNetworksCmd().withFilter("label", List.of("proctorlab.role=workspace")).exec()) {
			leftovers.add(UUID.fromString(network.getLabels().get("proctorlab.workspace")));
		}
		var volumes = docker.listVolumesCmd().withFilter("label", List.of("proctorlab.role=workspace")).exec().getVolumes();
		if (volumes != null) {
			volumes.forEach(volume -> leftovers.add(UUID.fromString(volume.getLabels().get("proctorlab.workspace"))));
		}
		leftovers.removeAll(withContainer);
		Instant now = Instant.now();
		leftoverSince.keySet().removeIf(id -> !leftovers.contains(id));
		int cleaned = 0;
		for (UUID id : leftovers) {
			Instant since = leftoverSince.computeIfAbsent(id, key -> now);
			if (!since.plus(grace).isAfter(now)) {
				remove(id);
				leftoverSince.remove(id);
				cleaned++;
			}
		}
		if (cleaned > 0) {
			log.info("Removed the network and volume of {} workspaces whose containers were gone", cleaned);
		}
		return cleaned;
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

	/** The container and its project volume (the network stays). Safe to repeat. */
	private void removeContainer(UUID workspaceId) {
		try {
			docker.removeContainerCmd(containerName(workspaceId)).withForce(true).withRemoveVolumes(true).exec();
		}
		catch (NotFoundException gone) {
			// nothing to remove
		}
		try {
			docker.removeVolumeCmd(volumeName(workspaceId)).exec();
		}
		catch (NotFoundException gone) {
			// nothing to remove
		}
	}

	/** Removes the container and its network. Safe to repeat. */
	void remove(UUID workspaceId) {
		expectRemoval(workspaceId);
		removeContainer(workspaceId);
		String network = networkName(workspaceId);
		try {
			// Whatever is still on the network (the gateway) is taken off it first: Docker refuses to remove a network in use.
			for (String attached : docker.inspectNetworkCmd().withNetworkId(network).exec().getContainers().keySet()) {
				try {
					docker.disconnectFromNetworkCmd().withNetworkId(network).withContainerId(attached).withForce(true).exec();
				}
				catch (com.github.dockerjava.api.exception.DockerException notConnected) {
					// it left already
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
