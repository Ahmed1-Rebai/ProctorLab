package com.proctorlab.platform.common;

/** A resource does not exist, or belongs to another institution (both answer 404). */
public class NotFoundException extends RuntimeException {

	private final String title;

	public NotFoundException(String title, String detail) {
		super(detail);
		this.title = title;
	}

	public String getTitle() {
		return title;
	}

}
