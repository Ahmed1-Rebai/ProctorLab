package com.proctorlab.platform.workspace;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.proctorlab.platform.workspace.WorkspaceApi.Capacity;
import com.proctorlab.platform.workspace.WorkspaceApi.PrewarmView;
import com.proctorlab.platform.workspace.WorkspaceApi.RunDetails;
import com.proctorlab.platform.workspace.WorkspaceApi.RunRequest;
import com.proctorlab.platform.workspace.WorkspaceApi.RunView;
import com.proctorlab.platform.workspace.WorkspaceApi.SessionWorkspaces;
import com.proctorlab.platform.workspace.WorkspaceApi.WorkspaceToken;
import com.proctorlab.platform.workspace.WorkspaceApi.WorkspaceView;

@RestController
class WorkspaceController {

	private static final String STAFF = "hasAnyRole('teacher', 'proctor', 'admin') and !hasAuthority('CLIENT_secure')";

	private static final String TEACHERS = "hasAnyRole('teacher', 'admin') and !hasAuthority('CLIENT_secure')";

	private final WorkspaceService workspaces;

	WorkspaceController(WorkspaceService workspaces) {
		this.workspaces = workspaces;
	}

	// ── Candidates (the web app and the Secure Client) ───────────────────

	@GetMapping("/api/attempts/{id}/workspace")
	WorkspaceView workspace(@PathVariable UUID id) {
		return workspaces.workspaceOf(id);
	}

	/** Gives the attempt its workspace, or starts one. Safe to repeat: poll the GET until it is READY. */
	@PostMapping("/api/attempts/{id}/workspace")
	WorkspaceView open(@PathVariable UUID id) {
		return workspaces.open(id);
	}

	@PostMapping("/api/attempts/{id}/workspace/token")
	WorkspaceToken token(@PathVariable UUID id) {
		return workspaces.token(id);
	}

	/** Queues a run in the shared pool. */
	@PostMapping("/api/attempts/{id}/runs")
	ResponseEntity<RunView> run(@PathVariable UUID id, @Valid @RequestBody RunRequest request) {
		RunView run = workspaces.run(id, request.kind());
		return ResponseEntity.status(HttpStatus.ACCEPTED)
			.location(ServletUriComponentsBuilder.fromCurrentContextPath().path("/api/attempts/{id}/runs/{run}").buildAndExpand(id, run.id()).toUri())
			.body(run);
	}

	@GetMapping("/api/attempts/{id}/runs")
	List<RunView> runs(@PathVariable UUID id) {
		return workspaces.runs(id);
	}

	@GetMapping("/api/attempts/{id}/runs/{runId}")
	RunDetails run(@PathVariable UUID id, @PathVariable UUID runId) {
		return workspaces.run(id, runId);
	}

	// ── Staff ────────────────────────────────────────────────────────────

	@GetMapping("/api/workspaces/capacity")
	@PreAuthorize(STAFF)
	Capacity capacity() {
		return workspaces.capacity();
	}

	@GetMapping("/api/sessions/{id}/workspaces")
	@PreAuthorize(STAFF)
	SessionWorkspaces forSession(@PathVariable UUID id) {
		return workspaces.forSession(id);
	}

	/** Starts the session's workspaces ahead of time (it also happens by itself 15 minutes before). */
	@PostMapping("/api/sessions/{id}/prewarm")
	@PreAuthorize(TEACHERS)
	PrewarmView prewarm(@PathVariable UUID id) {
		return workspaces.prewarm(id);
	}

}
