package com.proctorlab.platform.workspace;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import org.jspecify.annotations.Nullable;

import com.proctorlab.contracts.RunKind;

/** JSON shapes of the workspace API. */
public final class WorkspaceApi {

	private WorkspaceApi() {
	}

	public enum WorkspaceStatus {

		/** The runner is starting the container. */
		PROVISIONING,
		/** Started before the session, not yet given to a candidate. */
		WARM,
		/** The candidate can open it. */
		READY,
		/** The time is up: being archived and removed. */
		FREEZING,
		/** Archived and removed. */
		FROZEN,
		FAILED,
		/** A warm workspace nobody used. */
		REMOVED

	}

	/** The candidate's workspace. {@code path} is where the gateway serves it, once it is ready. */
	public record WorkspaceView(UUID id, WorkspaceStatus status, @Nullable String path, @Nullable String error,
			@Nullable Instant lastSavedAt) {
	}

	/** Opens the workspace through the gateway: {@code path} + the token (as an Authorization header, or {@code ?token=} once). */
	public record WorkspaceToken(String token, String path, Instant expiresAt) {
	}

	public record RunRequest(@NotNull RunKind kind) {
	}

	public enum RunStatus {

		QUEUED, RUNNING, SUCCEEDED, FAILED, TIMED_OUT, OUT_OF_MEMORY, ERROR

	}

	/**
	 * One run. {@code queuedMillis} is how long it waited for a slot of the pool, {@code runMillis}
	 * how long it executed; both are null until known.
	 */
	public record RunView(UUID id, RunKind kind, RunStatus status, Instant queuedAt, @Nullable Instant startedAt,
			@Nullable Instant finishedAt, @Nullable Integer exitCode, boolean truncated, @Nullable String error,
			@Nullable Long queuedMillis, @Nullable Long runMillis) {
	}

	public record RunDetails(RunView run, String output) {
	}

	/** How many workspaces exist against how many may. */
	public record Capacity(int limit, int used) {
	}

	/** What pre-warming a session did: workspaces already waiting, started now, and the capacity left. */
	public record PrewarmView(int needed, int alreadyWarm, int created, Capacity capacity) {
	}

	/** A session's workspaces, for the teacher. */
	public record SessionWorkspaces(boolean coding, @Nullable String image, int invited, int warm, int provisioning, int inUse,
			int frozen, int failed, Capacity capacity, @Nullable Instant prewarmedAt) {
	}

}
