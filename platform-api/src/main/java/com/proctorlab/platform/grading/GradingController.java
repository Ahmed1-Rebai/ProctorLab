package com.proctorlab.platform.grading;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.grading.GradingApi.Gradebook;
import com.proctorlab.platform.grading.GradingApi.GradingView;
import com.proctorlab.platform.grading.GradingApi.ReferenceCheckView;
import com.proctorlab.platform.grading.GradingApi.RejudgeView;
import com.proctorlab.platform.grading.GradingApi.Review;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

/** Grading, for teachers and administrators. */
@RestController
@PreAuthorize("hasAnyRole('teacher', 'admin') and !hasAuthority('CLIENT_secure')")
class GradingController {

	private static final MediaType TEXT_CSV = MediaType.parseMediaType("text/csv");

	private final GradingService grading;

	private final ReviewService review;

	GradingController(GradingService grading, ReviewService review) {
		this.grading = grading;
		this.review = review;
	}

	/** The latest check of a coding task's hidden tests against its solution. */
	@GetMapping("/api/exams/{examId}/items/{itemId}/reference-check")
	ReferenceCheckView referenceCheck(@PathVariable UUID examId, @PathVariable UUID itemId) {
		return grading.referenceCheck(examId, itemId);
	}

	/** Runs the hidden tests against the solution, in the pool: 202, then poll the GET. */
	@PostMapping("/api/exams/{examId}/items/{itemId}/reference-check")
	ResponseEntity<GradingView> checkReference(@PathVariable UUID examId, @PathVariable UUID itemId) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(grading.checkReference(examId, itemId));
	}

	@GetMapping("/api/attempts/{id}/review")
	Review review(@PathVariable UUID id) {
		return review.review(id);
	}

	/** Grades one candidate again, with the session's hidden tests. */
	@PostMapping("/api/attempts/{id}/rejudge")
	ResponseEntity<RejudgeView> rejudgeAttempt(@PathVariable UUID id) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(grading.rejudgeAttempt(id));
	}

	/** Gives the session the hidden tests the exam has now, and grades every candidate again. */
	@PostMapping("/api/sessions/{id}/rejudge")
	ResponseEntity<RejudgeView> rejudgeSession(@PathVariable UUID id) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(grading.rejudgeSession(id));
	}

	/** The session's results with the coding task's tests: JSON by default, CSV when asked for text/csv. */
	@GetMapping(path = "/api/sessions/{id}/gradebook", produces = { MediaType.APPLICATION_JSON_VALUE, "text/csv" })
	@ApiResponse(responseCode = "200", content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Gradebook.class)),
			@Content(mediaType = "text/csv") })
	ResponseEntity<?> gradebook(@PathVariable UUID id,
			@RequestHeader(value = HttpHeaders.ACCEPT, defaultValue = MediaType.APPLICATION_JSON_VALUE) String accept) {
		Gradebook gradebook = review.gradebook(id);
		boolean csv = MediaType.parseMediaTypes(accept).stream().anyMatch(TEXT_CSV::equalsTypeAndSubtype);
		if (!csv) {
			return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(gradebook);
		}
		return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"gradebook-" + id + ".csv\"").body(GradebookCsv.write(gradebook));
	}

}
