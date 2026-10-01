package com.proctorlab.runner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.BuildImageResultCallback;
import com.github.dockerjava.api.exception.DockerClientException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.BuildResponseItem;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.PushResponseItem;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.RunFinished;
import com.proctorlab.contracts.RunKind;

/**
 * Builds an environment image, pushes it to the registry, then checks it the way exams will run it:
 * without network, with limited CPU, memory and processes, and without Linux capabilities. The
 * check waits for code-server to answer and runs the template's check.sh (the starter project must
 * build and pass its tests offline).
 */
@Service
class EnvironmentBuilder {

	/** Runs inside every environment image. */
	static final String CHECK_SCRIPT = "/opt/proctorlab/check.sh";

	private static final Logger log = LoggerFactory.getLogger(EnvironmentBuilder.class);

	private final DockerClient docker;

	private final RabbitTemplate rabbit;

	private final RunnerProperties properties;

	private final SandboxRunner sandboxes;

	private final DockerWorkspaces workspaces;

	EnvironmentBuilder(DockerClient docker, RabbitTemplate rabbit, RunnerProperties properties, SandboxRunner sandboxes,
			DockerWorkspaces workspaces) {
		this.docker = docker;
		this.rabbit = rabbit;
		this.properties = properties;
		this.sandboxes = sandboxes;
		this.workspaces = workspaces;
	}

	void build(BuildEnvironment command) {
		BuildReporter report = new BuildReporter(rabbit, command.buildId(), command.institutionId());
		String image = properties.registry() + "/" + command.image();
		log.info("Building {} from template {}", image, command.template());
		report.line("▶ Building " + image + " from the " + command.template().directory() + " template");
		try (BuildContext context = BuildContext.prepare(command.template(), command.files())) {
			buildImage(context, image, report);
			report.line("▶ Pushing to the registry");
			push(image, report);
			// Identical images built for several environments share one image id, with a digest per
			// repository: take the one of the repository just pushed.
			String repository = image.substring(0, image.lastIndexOf(':'));
			String digest = docker.inspectImageCmd(image).exec().getRepoDigests().stream()
				.filter(d -> d.startsWith(repository + "@")).findFirst()
				.orElseThrow(() -> new DockerClientException("The registry did not return a digest for " + repository));
			report.line("▶ Checking the image without network");
			List<String> checks = smokeTest(image, command.buildId().toString(), report);
			report.line("✓ Ready: " + digest);
			report.succeeded(image, digest, checks);
		}
		catch (Exception e) {
			log.warn("Build {} failed: {}", command.buildId(), e.getMessage());
			report.failed(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
		}
	}

	private void buildImage(BuildContext context, String image, BuildReporter report) throws InterruptedException {
		docker.buildImageCmd(context.directory().toFile())
			.withTags(Set.of(image))
			.withRemove(true)
			.exec(new BuildImageResultCallback() {
				@Override
				public void onNext(BuildResponseItem item) {
					if (item.getStream() != null) {
						item.getStream().lines().filter(line -> !line.isBlank()).forEach(report::line);
					}
					super.onNext(item);
				}
			})
			.awaitImageId(properties.buildTimeout().toSeconds(), TimeUnit.SECONDS);
	}

	private void push(String image, BuildReporter report) throws InterruptedException {
		int colon = image.lastIndexOf(':');
		var result = docker.pushImageCmd(image.substring(0, colon)).withTag(image.substring(colon + 1))
			.exec(new ResultCallback.Adapter<PushResponseItem>() {
				private String lastStatus;

				@Override
				public void onNext(PushResponseItem item) {
					if (item.isErrorIndicated()) {
						onError(new DockerClientException("Push failed: " + (item.getErrorDetail() == null ? item.getError() : item.getErrorDetail().getMessage())));
						return;
					}
					// Progress lines repeat for every layer: report each new status once.
					if (item.getStatus() != null && !item.getStatus().equals(lastStatus) && item.getProgressDetail() == null) {
						lastStatus = item.getStatus();
						report.line(item.getStatus());
					}
				}
			});
		if (!result.awaitCompletion(properties.buildTimeout().toSeconds(), TimeUnit.SECONDS)) {
			throw new DockerClientException("The push did not finish in time");
		}
	}

	private List<String> smokeTest(String image, String buildId, BuildReporter report) throws InterruptedException, java.io.IOException {
		String name = "proctorlab-check-" + buildId;
		// The limits of a candidate's workspace: the smoke test checks the image under the same conditions.
		RunnerProperties.Workspace limits = properties.workspace();
		String container = docker.createContainerCmd(image)
			.withName(name)
			.withHostConfig(HostConfig.newHostConfig()
				.withNetworkMode("none")
				.withMemory(limits.memory().toBytes())
				.withMemorySwap(limits.memory().toBytes())
				.withMemoryReservation(limits.memoryReservation().toBytes())
				.withCpuShares(limits.cpuShares())
				.withNanoCPUs((long) (limits.cpus() * 1_000_000_000L))
				.withPidsLimit(limits.pids())
				.withCapDrop(Capability.ALL)
				.withSecurityOpts(List.of("no-new-privileges")))
			.exec().getId();
		try {
			docker.startContainerCmd(container).exec();
			Instant deadline = Instant.now().plus(properties.smokeTestTimeout());
			while (exec(container, List.of("curl", "-fsS", "http://127.0.0.1:8080/healthz"), line -> {
			}) != 0) {
				if (Instant.now().isAfter(deadline)) {
					throw new DockerClientException("code-server did not answer within " + properties.smokeTestTimeout().toSeconds() + " s");
				}
				Thread.sleep(1000);
			}
			report.line("✓ code-server answers (no network, " + limits.memory().toMegabytes() + " MB ceiling, no capabilities)");
			int exit = exec(container, List.of(CHECK_SCRIPT), line -> report.line("  " + line));
			if (exit != 0) {
				throw new DockerClientException("The starter project does not build or test offline (check.sh exited with " + exit + ")");
			}
			report.line("✓ The starter project builds and its tests run offline");
			// The way candidates run code: a sandbox of the pool, filled with the workspace's files.
			Path files = workspaces.tarToFile(name, properties.pool().maxInput().toBytes());
			try {
				for (RunKind kind : RunKind.values()) {
					var result = sandboxes.execute(image, name + "-" + kind.name().toLowerCase(), files, kind, 120);
					result.output().lines().filter(line -> !line.isBlank()).limit(12).forEach(line -> report.line("  " + line));
					if (result.outcome() != RunFinished.Outcome.SUCCEEDED) {
						throw new DockerClientException("A " + kind + " in a pool sandbox failed (" + result.outcome() + ", exit code "
								+ result.exitCode() + (result.error() == null ? "" : ": " + result.error()) + ")");
					}
				}
			}
			finally {
				Files.deleteIfExists(files);
			}
			report.line("✓ Run and Test work in a pool sandbox (read-only, no network, 1 CPU, 1 GB)");
			return List.of("code-server answers without network", "the starter project builds and tests offline",
					"Run and Test work in a pool sandbox");
		}
		finally {
			try {
				docker.removeContainerCmd(container).withForce(true).exec();
			}
			catch (NotFoundException alreadyGone) {
				// nothing to clean
			}
		}
	}

	/** Runs a command in the container; returns its exit code. */
	private int exec(String container, List<String> command, Consumer<String> output) throws InterruptedException {
		String id = docker.execCreateCmd(container).withCmd(command.toArray(String[]::new))
			.withAttachStdout(true).withAttachStderr(true).exec().getId();
		StringBuilder partial = new StringBuilder();
		docker.execStartCmd(id).exec(new ResultCallback.Adapter<Frame>() {
			@Override
			public void onNext(Frame frame) {
				partial.append(new String(frame.getPayload(), java.nio.charset.StandardCharsets.UTF_8));
				int newline;
				while ((newline = partial.indexOf("\n")) >= 0) {
					output.accept(partial.substring(0, newline));
					partial.delete(0, newline + 1);
				}
			}
		}).awaitCompletion(properties.smokeTestTimeout().toSeconds(), TimeUnit.SECONDS);
		if (!partial.isEmpty()) {
			output.accept(partial.toString());
		}
		Long exit = docker.inspectExecCmd(id).exec().getExitCodeLong();
		return exit == null ? -1 : exit.intValue();
	}

}
