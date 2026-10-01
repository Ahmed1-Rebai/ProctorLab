package com.proctorlab.platform.common;

import org.springframework.http.HttpStatus;

/** A request that cannot be served, answered as a problem with this status, title and detail. */
public class ProblemException extends RuntimeException {

	private final HttpStatus status;

	private final String title;

	public ProblemException(HttpStatus status, String title, String detail) {
		super(detail);
		this.status = status;
		this.title = title;
	}

	public static ProblemException conflict(String title, String detail) {
		return new ProblemException(HttpStatus.CONFLICT, title, detail);
	}

	public static ProblemException forbidden(String title, String detail) {
		return new ProblemException(HttpStatus.FORBIDDEN, title, detail);
	}

	public static ProblemException badRequest(String title, String detail) {
		return new ProblemException(HttpStatus.BAD_REQUEST, title, detail);
	}

	public static ProblemException tooManyRequests(String title, String detail) {
		return new ProblemException(HttpStatus.TOO_MANY_REQUESTS, title, detail);
	}

	public static ProblemException unavailable(String title, String detail) {
		return new ProblemException(HttpStatus.SERVICE_UNAVAILABLE, title, detail);
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getTitle() {
		return title;
	}

}
