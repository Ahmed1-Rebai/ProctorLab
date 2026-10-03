package com.proctorlab.runner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunCode;
import com.proctorlab.contracts.RunFinished;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.RunKind;
import com.proctorlab.contracts.RunStarted;

/**
 * Runs a candidate's code in the shared pool. The sandbox is a throw-away container made from the
 * workspace's image: no network, a read-only root, its own CPU, memory and process limits, and a
 * RAM disk that receives a copy of the candidate's files (so a run never touches the workspace, and
 * a program that fills the disk only fills that RAM disk). Whoever calls this holds a slot of the
 * pool: {@link RunListener} has one consumer per slot.
 */
@Service
class SandboxRunner {

	private static final Logger log = LoggerFactory.getLogger(SandboxRunner.class);

	private final DockerClient docker;

	private final DockerWorkspaces workspaces;

	private final RabbitTemplate rabbit;

	private final RunnerProperties properties;

	private final AtomicInteger running = new AtomicInteger();

	private final MeterRegistry meters;

	SandboxRunner(DockerClient docker, DockerWorkspaces workspaces, RabbitTemplate rabbit, RunnerProperties properties, MeterRegistry meters) {
		this.docker = docker;
		this.workspaces = workspaces;
		this.rabbit = rabbit;
		this.properties = properties;
		this.meters = meters;
		Gauge.builder("proctorlab.runner.slots", properties.pool(), RunnerProperties.Pool::slots).description("Slots of the shared pool").register(meters);
		Gauge.builder("proctorlab.runner.slots.busy", running, AtomicInteger::get).description("Slots of the shared pool in use now").register(meters);
	}

	void run(RunCode command) {
		report(new RunStarted(command.runId(), command.institutionId(), Instant.now()));
		log.info("Run {} ({}) starts: {} of {} slots busy", command.runId(), command.kind(), running.incrementAndGet(), properties.pool().slots());
		Path input = null;
		try {
			input = workspaces.tarToFile(DockerWorkspaces.containerName(command.workspaceId()), properties.pool().maxInput().toBytes());
			Result result = execute(command.image(), "run-" + command.runId(), input, command.kind(), command.timeoutSeconds());
			report(new RunFinished(command.runId(), command.institutionId(), result.outcome(), result.exitCode(), result.output(),
					result.truncated(), Instant.now(), result.error()));
			meters.counter("proctorlab.runner.runs", "outcome", result.outcome().name()).increment();
		}
		catch (Exception e) {
			String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage().strip().lines().findFirst().orElse("");
			log.warn("Run {} could not run: {}", command.runId(), message);
			report(new RunFinished(command.runId(), command.institutionId(), Outcome.ERROR, null, "", false, Instant.now(), message));
			meters.counter("proctorlab.runner.runs", "outcome", Outcome.ERROR.name()).increment();
		}
		finally {
			running.decrementAndGet();
			if (input != null) {
				try {
					Files.deleteIfExists(input);
				}
				catch (IOException ignored) {
					// a temporary file
				}
			}
		}
	}

	/** What a sandbox did. */
	record Result(Outcome outcome, Integer exitCode, String output, boolean truncated, String error) {
	}

	/** What to run in a sandbox, and how. {@code prepare} is a shell command run before the files are unpacked. */
	record Spec(String image, String name, Path input, String prepare, String script, Map<String, String> env, int timeoutSeconds,
			long maxOutputBytes) {
	}

	/** Runs the script of {@code kind} on the candidate's files (a tar of the workspace folder) in a new sandbox. */
	Result execute(String image, String name, Path input, RunKind kind, int timeoutSeconds) throws IOException, InterruptedException {
		return execute(new Spec(image, name, input, "true", kind.script(), Map.of(), timeoutSeconds, properties.pool().maxOutput().toBytes()));
	}

	Result execute(Spec spec) throws IOException, InterruptedException {
		RunnerProperties.Pool pool = properties.pool();
		long size = Files.size(spec.input());
		// The files arrive on the standard input, exactly `size` bytes of tar: no end-of-file is needed.
		String script = "(" + spec.prepare() + ") && head -c " + size + " | tar -xi -C /home/coder --no-same-owner && cd " + DockerWorkspaces.FOLDER
				+ " && exec " + spec.script() + " 2>&1";
		List<String> env = new java.util.ArrayList<>(List.of("HOME=/home/coder", "CI=true", "PYTHONDONTWRITEBYTECODE=1", "TERM=dumb"));
		spec.env().forEach((name, value) -> env.add(name + "=" + value));
		workspaces.ensureImage(spec.image());
		String sandbox = docker.createContainerCmd(spec.image())
			.withName(spec.name())
			.withLabels(Map.of("proctorlab.role", "sandbox"))
			.withEntrypoint("/bin/sh", "-c")
			.withCmd(script)
			.withWorkingDir("/home/coder")
			.withEnv(env)
			.withStdinOpen(true).withStdInOnce(true).withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
			.withHostConfig(HostConfig.newHostConfig()
				.withNetworkMode("none")
				.withReadonlyRootfs(true)
				.withTmpFs(Map.of(
						DockerWorkspaces.FOLDER, "rw,exec,nosuid,nodev,size=" + pool.workspaceSize().toMegabytes() + "m,uid=1000,gid=1000,mode=0755",
						"/tmp", "rw,exec,nosuid,nodev,size=128m"))
				.withMemory(pool.memory().toBytes())
				.withMemorySwap(pool.memory().toBytes())
				.withNanoCPUs((long) (pool.cpus() * 1_000_000_000L))
				.withPidsLimit(pool.pids())
				.withCapDrop(Capability.ALL)
				.withSecurityOpts(List.of("no-new-privileges")))
			.exec().getId();
		Capture output = new Capture((int) spec.maxOutputBytes());
		int timeoutSeconds = spec.timeoutSeconds();
		try (InputStream stdin = Files.newInputStream(spec.input())) {
			ResultCallback.Adapter<Frame> attached = docker.attachContainerCmd(sandbox)
				.withStdIn(stdin).withStdOut(true).withStdErr(true).withFollowStream(true)
				.exec(new ResultCallback.Adapter<>() {
					@Override
					public void onNext(Frame frame) {
						output.add(frame.getPayload());
					}
				});
			attached.awaitStarted(10, TimeUnit.SECONDS);
			docker.startContainerCmd(sandbox).exec();
			boolean finished = attached.awaitCompletion(timeoutSeconds, TimeUnit.SECONDS);
			if (!finished) {
				docker.killContainerCmd(sandbox).exec();
				attached.awaitCompletion(5, TimeUnit.SECONDS);
				return new Result(Outcome.TIMED_OUT, null, output.text(), output.truncated(), "Stopped after " + timeoutSeconds + " seconds.");
			}
			var state = docker.inspectContainerCmd(sandbox).exec().getState();
			Long exit = state.getExitCodeLong();
			if (Boolean.TRUE.equals(state.getOOMKilled())) {
				return new Result(Outcome.OUT_OF_MEMORY, exit == null ? null : exit.intValue(), output.text(), output.truncated(),
						"Stopped: the program used more than " + pool.memory().toMegabytes() + " MB of memory.");
			}
			int code = exit == null ? -1 : exit.intValue();
			return new Result(code == 0 ? Outcome.SUCCEEDED : Outcome.FAILED, code, output.text(), output.truncated(), null);
		}
		finally {
			try {
				docker.removeContainerCmd(sandbox).withForce(true).withRemoveVolumes(true).exec();
			}
			catch (NotFoundException gone) {
				// already removed
			}
		}
	}

	private void report(com.proctorlab.contracts.RunnerEvent event) {
		rabbit.convertAndSend(Messaging.EVENTS, event.route(), event);
	}

	/** The start of the output, up to a limit. */
	private static final class Capture {

		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		private final int limit;

		private boolean truncated;

		Capture(int limit) {
			this.limit = limit;
		}

		synchronized void add(byte[] payload) {
			int room = limit - bytes.size();
			if (payload.length > room) {
				truncated = true;
			}
			if (room > 0) {
				bytes.write(payload, 0, Math.min(room, payload.length));
			}
		}

		synchronized String text() {
			return bytes.toString(StandardCharsets.UTF_8);
		}

		synchronized boolean truncated() {
			return truncated;
		}

	}

}
