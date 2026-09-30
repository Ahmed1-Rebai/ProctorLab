package com.proctorlab.platform.common;

import java.util.List;
import java.util.Map;

import tools.jackson.core.JacksonException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.proctorlab.platform.tenancy.MissingInstitutionException;

/** Every API error is answered as RFC 9457 Problem Details ({@code application/problem+json}). */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(NotFoundException.class)
	ProblemDetail notFound(NotFoundException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
		problem.setTitle(exception.getTitle());
		return problem;
	}

	@ExceptionHandler(ProblemException.class)
	ProblemDetail problem(ProblemException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(exception.getStatus(), exception.getMessage());
		problem.setTitle(exception.getTitle());
		return problem;
	}

	/** Someone else changed the same data in the meantime; the client can reload and try again. */
	@ExceptionHandler(ObjectOptimisticLockingFailureException.class)
	ProblemDetail concurrentChange(ObjectOptimisticLockingFailureException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"This was changed by another request at the same time. Please try again.");
		problem.setTitle("Changed concurrently");
		return problem;
	}

		@ExceptionHandler(MissingInstitutionException.class)
	ProblemDetail missingInstitution(MissingInstitutionException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
		problem.setTitle("No institution");
		return problem;
	}

	/** Adds one entry per invalid field, e.g. {"field": "title", "message": "must not be blank"}. */
	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail problem = exception.getBody();
		problem.setTitle("Invalid request");
		problem.setDetail("Some fields are missing or invalid.");
		List<Map<String, String>> errors = exception.getBindingResult().getAllErrors().stream()
			.map(error -> Map.of(
					"field", error instanceof org.springframework.validation.FieldError field ? field.getField() : error.getObjectName(),
					"message", String.valueOf(error.getDefaultMessage())))
			.toList();
		problem.setProperty("errors", errors);
		return handleExceptionInternal(exception, problem, headers, status, request);
	}

	/** Names the field when the JSON cannot be read, e.g. a missing {@code durationMinutes}. */
	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "The request body is not valid JSON.");
		problem.setTitle("Invalid request");
		if (exception.getCause() instanceof JacksonException json && !json.getPath().isEmpty()) {
			String field = fieldPath(json.getPath());
			problem.setDetail("Some fields are missing or invalid.");
			problem.setProperty("errors", List.of(Map.of("field", field, "message", "is missing or has the wrong type")));
		}
		return handleExceptionInternal(exception, problem, headers, status, request);
	}

	/** {@code content.options[1].correct} */
	private static String fieldPath(List<JacksonException.Reference> path) {
		StringBuilder field = new StringBuilder();
		for (JacksonException.Reference reference : path) {
			if (reference.getPropertyName() != null) {
				field.append(field.isEmpty() ? "" : ".").append(reference.getPropertyName());
			}
			else if (reference.getIndex() >= 0) {
				field.append('[').append(reference.getIndex()).append(']');
			}
		}
		return field.toString();
	}

}
