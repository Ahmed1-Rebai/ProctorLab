package com.proctorlab.platform.environment;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.environment.EnvironmentApi.BuildDetails;
import com.proctorlab.platform.environment.EnvironmentApi.BuildView;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentDetails;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentRequest;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentSummary;
import com.proctorlab.platform.environment.EnvironmentApi.TemplateView;

@RestController
@RequestMapping("/api/environments")
@PreAuthorize("hasAnyRole('teacher', 'admin')")
class EnvironmentController {

	private final EnvironmentService environments;

	EnvironmentController(EnvironmentService environments) {
		this.environments = environments;
	}

	@GetMapping("/templates")
	List<TemplateView> templates() {
		return environments.templates();
	}

	@GetMapping
	List<EnvironmentSummary> list() {
		return environments.list();
	}

	@PostMapping
	ResponseEntity<EnvironmentDetails> create(@Valid @RequestBody EnvironmentRequest request) {
		EnvironmentDetails created = environments.create(request);
		return ResponseEntity.created(URI.create("/api/environments/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	EnvironmentDetails get(@PathVariable UUID id) {
		return environments.get(id);
	}

	@PutMapping("/{id}")
	EnvironmentDetails update(@PathVariable UUID id, @Valid @RequestBody EnvironmentRequest request) {
		return environments.update(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		environments.delete(id);
	}

	/** Queues a build: 202, then follow it on /builds/{buildId}. */
	@PostMapping("/{id}/builds")
	@ResponseStatus(HttpStatus.ACCEPTED)
	BuildView build(@PathVariable UUID id) {
		return environments.build(id);
	}

	/** A build's status and output so far. */
	@GetMapping("/{id}/builds/{buildId}")
	BuildDetails build(@PathVariable UUID id, @PathVariable UUID buildId) {
		return environments.buildDetails(id, buildId);
	}

}
