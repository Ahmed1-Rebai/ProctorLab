package com.proctorlab.platform.proctoring;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Signing keys for event batches: HMAC-SHA256 keys derived from the server secret, one per attempt
 * and monitoring epoch. They are never stored; the server derives the key again to check a batch.
 */
@Component
class EventKeys {

	private static final String PREFIX = "sha256=";

	private final byte[] secret;

	EventKeys(ProctoringProperties properties) {
		this.secret = Base64.getDecoder().decode(properties.eventSecret());
		if (secret.length < 32) {
			throw new IllegalArgumentException("proctorlab.proctoring.event-secret must be at least 32 bytes (Base64)");
		}
	}

	byte[] key(UUID attemptId, int epoch) {
		return hmac(secret, ("proctoring-events:" + attemptId + ":" + epoch).getBytes(StandardCharsets.UTF_8));
	}

	/** Whether the header is {@code sha256=<hex>} of the body with this key (compared in constant time). */
	boolean verify(byte[] key, byte[] body, @Nullable String header) {
		if (header == null || !header.startsWith(PREFIX)) {
			return false;
		}
		try {
			return MessageDigest.isEqual(hmac(key, body), HexFormat.of().parseHex(header.substring(PREFIX.length())));
		}
		catch (IllegalArgumentException malformedHex) {
			return false;
		}
	}

	static byte[] hmac(byte[] key, byte[] data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(key, "HmacSHA256"));
			return mac.doFinal(data);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("HmacSHA256 is not available", e);
		}
	}

}
