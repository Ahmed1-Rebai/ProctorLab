package com.proctorlab.runner;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Container;
import com.github.dockerjava.api.model.Event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.proctorlab.contracts.WorkspaceLost;

/**
 * Notices when a workspace's container stops or disappears without the runner having asked: the Docker Engine's events
 * ({@code die}, {@code destroy}), and every so often a look at the stopped ones, in case an event was missed while the
 * runner was down. Each is reported once; the API starts the workspace again from its latest autosave.
 */
class WorkspaceWatcher implements AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(WorkspaceWatcher.class);

	private final DockerClient docker;

	private final DockerWorkspaces workspaces;

	private final Consumer<WorkspaceLost> sink;

	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "workspace-watcher");
		thread.setDaemon(true);
		return thread;
	});

	private final Map<UUID, Instant> reported = new ConcurrentHashMap<>();

	private volatile ResultCallback.Adapter<Event> events;

	private volatile boolean closed;

	WorkspaceWatcher(DockerClient docker, DockerWorkspaces workspaces, Consumer<WorkspaceLost> sink) {
		this.docker = docker;
		this.workspaces = workspaces;
		this.sink = sink;
	}

	/** Starts listening, and looking: the first look is at once. */
	WorkspaceWatcher start() {
		listen();
		scheduler.scheduleWithFixedDelay(this::lookAtStopped, 2, 30, TimeUnit.SECONDS);
		return this;
	}

	private void listen() {
		if (closed) {
			return;
		}
		try {
			events = docker.eventsCmd().withEventFilter("die", "destroy").withLabelFilter("proctorlab.role=workspace")
				.exec(new ResultCallback.Adapter<Event>() {
					@Override
					public void onNext(Event event) {
						try {
							handle(event);
						}
						catch (RuntimeException e) {
							log.warn("Could not handle the Docker event {}: {}", event.getStatus(), e.getMessage());
						}
					}

					@Override
					public void onError(Throwable error) {
						log.warn("The Docker events stream failed: {}", error.getMessage());
						resubscribe();
					}

					@Override
					public void onComplete() {
						resubscribe();
					}
				});
		}
		catch (RuntimeException e) {
			log.warn("Could not listen to the Docker events: {}", e.getMessage());
			resubscribe();
		}
	}

	private void resubscribe() {
		if (!closed) {
			scheduler.schedule(this::listen, 5, TimeUnit.SECONDS);
		}
	}

	private void handle(Event event) {
		Map<String, String> labels = event.getActor() == null || event.getActor().getAttributes() == null ? Map.of() : event.getActor().getAttributes();
		String id = labels.get("proctorlab.workspace");
		if (id == null) {
			return;
		}
		String exitCode = labels.get("exitCode");
		lost(UUID.fromString(id), labels.get("proctorlab.institution"),
				"destroy".equals(event.getStatus()) ? "the container was removed" : "the container stopped" + (exitCode == null ? "" : " (exit code " + exitCode + ")"));
	}

	/** The containers that are stopped but that the runner did not stop: events missed while it was not running. */
	void lookAtStopped() {
		try {
			List<Container> stopped = docker.listContainersCmd().withShowAll(true).withLabelFilter(List.of("proctorlab.role=workspace"))
				.withStatusFilter(List.of("exited", "dead")).exec();
			for (Container container : stopped) {
				String id = container.getLabels().get("proctorlab.workspace");
				if (id != null) {
					lost(UUID.fromString(id), container.getLabels().get("proctorlab.institution"), "the container stopped");
				}
			}
		}
		catch (RuntimeException e) {
			log.debug("Could not look at the stopped workspaces: {}", e.getMessage());
		}
	}

	private void lost(UUID workspaceId, String institutionId, String reason) {
		if (workspaces.removalExpected(workspaceId) || institutionId == null) {
			return;
		}
		Instant now = Instant.now();
		Instant before = reported.put(workspaceId, now);
		if (before != null && before.plusSeconds(20).isAfter(now)) {
			return;
		}
		reported.values().removeIf(at -> at.plusSeconds(120).isBefore(now));
		log.warn("Workspace {} was lost: {}", workspaceId, reason);
		sink.accept(new WorkspaceLost(workspaceId, institutionId, reason));
	}

	@Override
	public void close() {
		closed = true;
		scheduler.shutdownNow();
		ResultCallback.Adapter<Event> current = events;
		if (current != null) {
			try {
				current.close();
			}
			catch (java.io.IOException ignored) {
				// shutting down
			}
		}
	}

}
