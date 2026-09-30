package com.proctorlab.platform.exam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.SessionApi.InviteRequest;
import com.proctorlab.platform.exam.SessionApi.InviteResult;
import com.proctorlab.platform.exam.SessionApi.SessionDetails;
import com.proctorlab.platform.exam.SessionApi.SessionRequest;
import com.proctorlab.platform.exam.SessionApi.SessionSummary;

/** Scheduling sessions and managing their candidates, for teachers and administrators. */
@RestController
@PreAuthorize("hasAnyRole('teacher', 'admin')")
class SessionController {

	private final ExamSessionService sessions;

	SessionController(ExamSessionService sessions) {
		this.sessions = sessions;
	}

	@PostMapping("/api/exams/{examId}/sessions")
	ResponseEntity<SessionDetails> schedule(@PathVariable UUID examId, @Valid @RequestBody SessionRequest request) {
		SessionDetails session = sessions.schedule(examId, request);
		return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentContextPath()
				.path("/api/sessions/{id}").buildAndExpand(session.id()).toUri())
			.body(session);
	}

	@GetMapping("/api/exams/{examId}/sessions")
	List<SessionSummary> listForExam(@PathVariable UUID examId) {
		return sessions.listForExam(examId);
	}

	@GetMapping("/api/sessions/{id}")
	SessionDetails details(@PathVariable UUID id) {
		return sessions.details(id);
	}

	@DeleteMapping("/api/sessions/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		sessions.delete(id);
	}

	@PostMapping("/api/sessions/{id}/candidates")
	InviteResult invite(@PathVariable UUID id, @Valid @RequestBody InviteRequest request) {
		return sessions.invite(id, request.emails());
	}

	/** Imports candidates from a CSV or text file: one email per line, or a column named "email". */
	@PostMapping(path = "/api/sessions/{id}/candidates/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	InviteResult importCandidates(@PathVariable UUID id, @RequestParam("file") MultipartFile file) throws IOException {
		if (file.isEmpty()) {
			throw ProblemException.badRequest("Empty file", "The uploaded file contains no emails.");
		}
		return sessions.importCsv(id, new String(file.getBytes(), StandardCharsets.UTF_8).lines().toList());
	}

	@DeleteMapping("/api/sessions/{id}/candidates/{email}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void uninvite(@PathVariable UUID id, @PathVariable String email) {
		sessions.uninvite(id, email);
	}

}
