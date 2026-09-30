package com.proctorlab.platform.proctoring;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.proctoring.MonitorApi.Alert;
import com.proctorlab.platform.proctoring.MonitorApi.MessageRequest;
import com.proctorlab.platform.proctoring.MonitorApi.MonitorSnapshot;
import com.proctorlab.platform.proctoring.MonitorApi.ProctorMessage;
import com.proctorlab.platform.proctoring.MonitorApi.ReviewRequest;
import com.proctorlab.platform.proctoring.MonitorApi.TerminateRequest;

/** The live proctor dashboard, and the proctor's actions. Updates follow on /topic/sessions/{id}/monitor. */
@RestController
class MonitorController {

	private static final String STAFF = "hasAnyRole('teacher', 'proctor', 'admin') and !hasAuthority('CLIENT_secure')";

	private final MonitorService monitor;

	MonitorController(MonitorService monitor) {
		this.monitor = monitor;
	}

	@GetMapping("/api/sessions/{id}/monitor")
	@PreAuthorize(STAFF)
	MonitorSnapshot snapshot(@PathVariable UUID id) {
		return monitor.snapshot(id);
	}

	/** Confirm or dismiss a flag. */
	@PatchMapping("/api/events/{id}")
	@PreAuthorize(STAFF)
	Alert review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
		return monitor.review(id, request);
	}

	@PostMapping("/api/attempts/{id}/messages")
	@PreAuthorize(STAFF)
	ProctorMessage message(@PathVariable UUID id, @Valid @RequestBody MessageRequest request) {
		return monitor.message(id, request);
	}

	@PostMapping("/api/attempts/{id}/terminate")
	@PreAuthorize(STAFF)
	ProctorMessage terminate(@PathVariable UUID id, @Valid @RequestBody TerminateRequest request) {
		return monitor.terminate(id, request.reason());
	}

	/** The candidate's own messages (the Secure Client reads the ones it missed). */
	@GetMapping("/api/attempts/{id}/messages")
	List<ProctorMessage> messages(@PathVariable UUID id) {
		return monitor.messagesFor(id);
	}

}
