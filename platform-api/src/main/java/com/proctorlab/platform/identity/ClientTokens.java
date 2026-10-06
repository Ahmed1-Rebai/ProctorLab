package com.proctorlab.platform.identity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * Tokens for the ProctorLab Secure Client, signed by the API itself (HMAC-SHA256). They carry the
 * same identity claims as a Keycloak token, plus {@code client=secure} and the session id
 * ({@code sid}), and only open the exam endpoints (see {@link SecurityConfig}).
 */
@Component
public class ClientTokens {

	public static final String ISSUER = "proctorlab-secure-client";

	public static final String CLIENT_CLAIM = "client";

	public static final String SESSION_CLAIM = "sid";

	/** In a phone's check-in token: the attempt whose check-in it may do (and nothing else). */
	public static final String ATTEMPT_CLAIM = "att";

	/** {@code client} of a Secure Client token. */
	public static final String SECURE = "secure";

	/** {@code client} of a phone's check-in token. */
	public static final String MOBILE = "mobile";

	private final JwtEncoder encoder;

	private final NimbusJwtDecoder decoder;

	private final Clock clock;

	ClientTokens(@Value("${proctorlab.secure-client.token-secret}") String secret, Clock clock) {
		SecretKey key = new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA256");
		this.clock = clock;
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ZERO);
		expiry.setClock(clock);
		this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(expiry, new JwtIssuerValidator(ISSUER)));
	}

	public Jwt issue(String subject, Map<String, Object> claims, Instant expiresAt) {
		return issue(subject, claims, expiresAt, SECURE);
	}

	/** A token for {@code client} ({@link #SECURE} or {@link #MOBILE}), which decides the endpoints it opens. */
	public Jwt issue(String subject, Map<String, Object> claims, Instant expiresAt, String client) {
		JwtClaimsSet claimsSet = JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject(subject)
			.issuedAt(clock.instant())
			.expiresAt(expiresAt)
			.claims(all -> all.putAll(claims))
			.claim(CLIENT_CLAIM, client)
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claimsSet));
	}

	JwtDecoder decoder() {
		return decoder;
	}

}
