package com.proctorlab.platform.grading;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * Identifies what a grading ran: the image, the hidden tests and the solution. A reference check
 * only counts for an exam whose tests, solution and image are the ones it checked.
 */
final class Fingerprints {

	private Fingerprints() {
	}

	static String of(String image, Map<String, String> hiddenTests, Map<String, String> solution) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			update(digest, "image", Map.of("", image));
			update(digest, "hidden", hiddenTests);
			update(digest, "solution", solution);
			return HexFormat.of().formatHex(digest.digest());
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void update(MessageDigest digest, String section, Map<String, String> files) {
		digest.update((section + "\n").getBytes(StandardCharsets.UTF_8));
		new TreeMap<>(files).forEach((path, content) -> {
			byte[] name = path.getBytes(StandardCharsets.UTF_8);
			byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
			// Lengths first, so that no two different sets of files give the same input.
			digest.update((name.length + ":" + bytes.length + ":").getBytes(StandardCharsets.UTF_8));
			digest.update(name);
			digest.update(bytes);
		});
	}

}
