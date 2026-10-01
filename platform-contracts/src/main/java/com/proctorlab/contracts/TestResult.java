package com.proctorlab.contracts;

/** One test of a grading, read from the JUnit XML report the test tool wrote. */
public record TestResult(String name, String suite, Status status, String message, double seconds) {

	public enum Status {

		PASSED, FAILED, ERROR, SKIPPED

	}

}
