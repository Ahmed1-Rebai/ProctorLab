package com.proctorlab.runner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import com.proctorlab.contracts.FreezeWorkspace;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.ProvisionWorkspace;
import com.proctorlab.contracts.RunnerEvent;
import com.proctorlab.contracts.SnapshotWorkspace;
import com.proctorlab.contracts.WorkspaceFailed;
import com.proctorlab.contracts.WorkspaceFrozen;
import com.proctorlab.contracts.WorkspaceReady;
import com.proctorlab.contracts.WorkspaceSnapshotted;

/**
 * Provisions, snapshots and freezes workspaces. Commands for the same workspace run one at a time
 * (an autosave never overlaps the freeze). A command that fails is reported to the API, which
 * decides what to do, instead of being retried here.
 */
@Component
@RabbitListener(queues = Messaging.WORKSPACES_QUEUE, concurrency = "${proctorlab.runner.workspace-commands:4}")
class WorkspaceListener {

	private static final Logger log = LoggerFactory.getLogger(WorkspaceListener.class);

	private final DockerWorkspaces workspaces;

	private final ObjectStore store;

	private final RabbitTemplate rabbit;

	private final RunnerProperties properties;

	private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

	WorkspaceListener(DockerWorkspaces workspaces, ObjectStore store, RabbitTemplate rabbit, RunnerProperties properties) {
		this.workspaces = workspaces;
		this.store = store;
		this.rabbit = rabbit;
		this.properties = properties;
	}

	@RabbitHandler
	void on(ProvisionWorkspace command) {
		exclusively(command.workspaceId(), () -> {
			Path restore = null;
			try {
				if (command.restoreKey() != null) {
					restore = store.download(command.restoreKey());
				}
				workspaces.start(command.workspaceId(), command.image(), command.institutionId(), restore);
				report(new WorkspaceReady(command.workspaceId(), command.institutionId()));
			}
			catch (Exception e) {
				workspaces.remove(command.workspaceId());
				failed(command.workspaceId(), command.institutionId(), "provision", e);
			}
			finally {
				if (restore != null) {
					try {
						Files.deleteIfExists(restore);
					}
					catch (java.io.IOException ignored) {
						// a temporary file
					}
				}
			}
		});
	}

	@RabbitHandler
	void on(SnapshotWorkspace command) {
		exclusively(command.workspaceId(), () -> {
			Path archive = null;
			try {
				archive = workspaces.archive(command.workspaceId(), properties.workspace().maxArchive().toBytes());
				store.put(command.key(), archive);
				report(new WorkspaceSnapshotted(command.workspaceId(), command.institutionId(), command.key(), Files.size(archive)));
			}
			catch (Exception e) {
				failed(command.workspaceId(), command.institutionId(), "snapshot", e);
			}
			finally {
				delete(archive);
			}
		});
	}

	@RabbitHandler
	void on(FreezeWorkspace command) {
		exclusively(command.workspaceId(), () -> {
			Path archive = null;
			try {
				// Paused first: from this moment nothing in the workspace can change.
				long bytes = 0;
				if (command.key() != null) {
					workspaces.pause(command.workspaceId());
					archive = workspaces.archive(command.workspaceId(), properties.workspace().maxArchive().toBytes());
					store.put(command.key(), archive);
					bytes = Files.size(archive);
				}
				workspaces.remove(command.workspaceId());
				report(new WorkspaceFrozen(command.workspaceId(), command.institutionId(), command.key(), bytes));
				log.info("Workspace {} frozen and removed", command.workspaceId());
			}
			catch (Exception e) {
				// The container stays paused: nothing is lost, and the API can ask again.
				failed(command.workspaceId(), command.institutionId(), "freeze", e);
			}
			finally {
				delete(archive);
			}
		});
	}

	private void exclusively(UUID workspaceId, Runnable work) {
		ReentrantLock lock = locks.computeIfAbsent(workspaceId, id -> new ReentrantLock());
		lock.lock();
		try {
			work.run();
		}
		finally {
			lock.unlock();
		}
	}

	private void failed(UUID workspaceId, String institutionId, String command, Exception e) {
		String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage().strip().lines().findFirst().orElse("");
		log.warn("Workspace {}: {} failed: {}", workspaceId, command, message);
		report(new WorkspaceFailed(workspaceId, institutionId, command, message));
	}

	private void report(RunnerEvent event) {
		rabbit.convertAndSend(Messaging.EVENTS, event.route(), event);
	}

	private static void delete(Path file) {
		if (file != null) {
			try {
				Files.deleteIfExists(file);
			}
			catch (java.io.IOException ignored) {
				// a temporary file
			}
		}
	}

}
