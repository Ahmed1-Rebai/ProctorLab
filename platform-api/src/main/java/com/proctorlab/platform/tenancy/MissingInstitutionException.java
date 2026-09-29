package com.proctorlab.platform.tenancy;

/** The token of a signed-in user names no institution, so no tenant data can be served. */
public class MissingInstitutionException extends RuntimeException {

	public MissingInstitutionException() {
		super("Your account is not linked to an institution. Ask your administrator to add you to one.");
	}

}
