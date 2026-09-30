package com.proctorlab.platform.proctoring;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.proctoring.ProctoringApi.BatchReceipt;
import com.proctorlab.platform.proctoring.ProctoringApi.EventBatch;
import com.proctorlab.platform.proctoring.ProctoringApi.EventView;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidenceUpload;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidenceUploadRequest;
import com.proctorlab.platform.proctoring.ProctoringApi.MonitoringSession;

@RestController
class ProctoringController {

	private final ProctoringService proctoring;

	ProctoringController(ProctoringService proctoring) {
		this.proctoring = proctoring;
	}

	/** Secure Client: starts monitoring the attempt and returns the key to sign batches with. */
	@PostMapping("/api/attempts/{id}/monitoring")
	MonitoringSession startMonitoring(@PathVariable UUID id) {
		return proctoring.start(id);
	}

	/**
	 * Secure Client: a signed batch of events (also the heartbeat). The body is read as bytes, because
	 * the signature covers the exact bytes sent.
	 */
	@PostMapping(path = "/api/attempts/{id}/events", consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.ACCEPTED)
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = EventBatch.class)))
	BatchReceipt events(@PathVariable UUID id, @RequestBody byte[] body,
			@RequestHeader(name = ProctoringApi.SIGNATURE_HEADER, required = false) @Nullable String signature) {
		return proctoring.receive(id, body, signature);
	}

	/** Secure Client: where to upload a photo for an event (a presigned link to the object storage). */
	@PostMapping("/api/attempts/{id}/evidence-uploads")
	@ResponseStatus(HttpStatus.CREATED)
	EvidenceUpload evidenceUpload(@PathVariable UUID id, @Valid @RequestBody EvidenceUploadRequest request) {
		return proctoring.evidenceUpload(id, request);
	}

	/** Proctors and teachers: what happened during an attempt. */
	@GetMapping("/api/attempts/{id}/events")
	@PreAuthorize("hasAnyRole('teacher', 'proctor', 'admin') and !hasAuthority('CLIENT_secure')")
	List<EventView> events(@PathVariable UUID id) {
		return proctoring.events(id);
	}

}
