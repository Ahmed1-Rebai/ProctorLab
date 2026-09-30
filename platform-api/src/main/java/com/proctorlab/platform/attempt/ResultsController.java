package com.proctorlab.platform.attempt;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.attempt.AttemptApi.ResultRow;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

/** Session results for teachers: JSON by default, CSV when the client asks for text/csv. */
@RestController
@PreAuthorize("hasAnyRole('teacher', 'admin')")
class ResultsController {

	static final MediaType TEXT_CSV = MediaType.parseMediaType("text/csv");

	private final AttemptService attempts;

	ResultsController(AttemptService attempts) {
		this.attempts = attempts;
	}

	@GetMapping(path = "/api/sessions/{id}/results", produces = { MediaType.APPLICATION_JSON_VALUE, "text/csv" })
	@ApiResponse(responseCode = "200", content = {
			@Content(mediaType = MediaType.APPLICATION_JSON_VALUE, array = @ArraySchema(schema = @Schema(implementation = ResultRow.class))),
			@Content(mediaType = "text/csv") })
	ResponseEntity<?> results(@PathVariable UUID id,
			@RequestHeader(value = HttpHeaders.ACCEPT, defaultValue = MediaType.APPLICATION_JSON_VALUE) String accept) {
		List<ResultRow> rows = attempts.results(id);
		boolean csv = MediaType.parseMediaTypes(accept).stream().anyMatch(TEXT_CSV::equalsTypeAndSubtype);
		if (!csv) {
			return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(rows);
		}
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"results-" + id + ".csv\"")
			.body(ResultsCsv.write(rows));
	}

}
