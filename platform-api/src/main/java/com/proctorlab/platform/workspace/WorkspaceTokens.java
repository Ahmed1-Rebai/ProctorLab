package com.proctorlab.platform.workspace;

import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * Tokens that open one workspace through the gateway. The gateway checks them itself, with the same
 * secret (HMAC-SHA256): the issuer, the {@code typ} claim, the workspace id ({@code wid}, which must
 * be the one in the URL) and the expiry, which is never later than the attempt's deadline.
 */
@Component
class WorkspaceTokens {

	static final String ISSUER = "proctorlab-workspace";

	static final String TYPE = "workspace";

	private final JwtEncoder encoder;

	private final Clock clock;

	WorkspaceTokens(WorkspaceProperties properties, Clock clock) {
		SecretKey key = new SecretKeySpec(Base64.getDecoder().decode(properties.tokenSecret()), "HmacSHA256");
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		this.clock = clock;
	}

	String issue(String subject, UUID workspaceId, Instant expiresAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject(subject)
			.issuedAt(clock.instant())
			.expiresAt(expiresAt)
			.claim("typ", TYPE)
			.claim("wid", workspaceId.toString())
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

}
