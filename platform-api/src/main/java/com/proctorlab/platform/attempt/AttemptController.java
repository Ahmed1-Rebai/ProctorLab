package com.proctorlab.platform.attempt;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.proctorlab.platform.attempt.AttemptApi.AnswerRequest;
import com.proctorlab.platform.attempt.AttemptApi.AttemptView;
import com.proctorlab.platform.attempt.AttemptApi.MySession;
import com.proctorlab.platform.attempt.AttemptApi.StartRequest;

/** Taking an exam: open to any signed-in user, limited to the sessions they are invited to. */
@RestController
class AttemptController {

	private final AttemptService attempts;

	AttemptController(AttemptService attempts) {
		this.attempts = attempts;
	}

	@GetMapping("/api/my/sessions")
	List<MySession> mySessions() {
		return attempts.mySessions();
	}

	/** 201 when the attempt starts now, 200 when an attempt in progress is resumed. */
	@PostMapping("/api/sessions/{sessionId}/attempts")
	ResponseEntity<AttemptView> start(@PathVariable UUID sessionId, @Valid @RequestBody StartRequest request) {
		AttemptService.Started started = attempts.start(sessionId, request.accessCode());
		if (!started.created()) {
			return ResponseEntity.ok(started.attempt());
		}
		return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentContextPath()
				.path("/api/attempts/{id}").buildAndExpand(started.attempt().id()).toUri())
			.body(started.attempt());
	}

	@GetMapping("/api/attempts/{id}")
	AttemptView view(@PathVariable UUID id) {
		return attempts.view(id);
	}

	/** The picture of a question (Base64, so that the Secure Client, which only exchanges text with the API, can show it). */
	@GetMapping("/api/attempts/{id}/questions/{itemId}/image")
	com.proctorlab.platform.exam.ExamApi.ImageData questionImage(@PathVariable UUID id, @PathVariable UUID itemId) {
		return attempts.questionImage(id, itemId);
	}

	@PutMapping("/api/attempts/{id}/answers/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void answer(@PathVariable UUID id, @PathVariable UUID itemId, @Valid @RequestBody AnswerRequest request) {
		attempts.answer(id, itemId, request.selected());
	}

	@PostMapping("/api/attempts/{id}/submit")
	AttemptView submit(@PathVariable UUID id) {
		return attempts.submit(id);
	}

}
