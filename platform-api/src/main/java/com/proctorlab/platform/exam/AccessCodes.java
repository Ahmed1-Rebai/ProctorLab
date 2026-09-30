package com.proctorlab.platform.exam;

import java.security.SecureRandom;

/** Six-character codes that proctors read out; letters and digits that look alike are left out. */
final class AccessCodes {

	private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

	private static final SecureRandom RANDOM = new SecureRandom();

	private AccessCodes() {
	}

	static String generate() {
		StringBuilder code = new StringBuilder(6);
		for (int i = 0; i < 6; i++) {
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

}
