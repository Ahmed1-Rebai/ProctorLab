package com.proctorlab.gateway;

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.springframework.stereotype.Component;

/**
 * A token opens one workspace: it must be signed with the shared secret (HMAC-SHA256 only), be of
 * type {@code workspace}, carry the id of the workspace in the URL, and not be expired.
 */
@Component
class WorkspaceTokenVerifier {

	static final String ISSUER = "proctorlab-workspace";

	private final MACVerifier verifier;

	private final Clock clock;

	WorkspaceTokenVerifier(WorkspaceProperties properties, Clock clock) throws JOSEException {
		this.verifier = new MACVerifier(properties.secret());
		this.clock = clock;
	}

	/** The token's expiry when it opens the workspace {@code workspaceId}; empty otherwise. */
	Optional<Instant> verify(String token, String workspaceId) {
		try {
			SignedJWT jwt = SignedJWT.parse(token);
			if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(verifier)) {
				return Optional.empty();
			}
			JWTClaimsSet claims = jwt.getJWTClaimsSet();
			if (!ISSUER.equals(claims.getIssuer()) || !"workspace".equals(claims.getClaim("typ"))
					|| !workspaceId.equals(claims.getClaim("wid")) || claims.getExpirationTime() == null) {
				return Optional.empty();
			}
			Instant expires = claims.getExpirationTime().toInstant();
			return expires.isAfter(clock.instant()) ? Optional.of(expires) : Optional.empty();
		}
		catch (ParseException | JOSEException | RuntimeException e) {
			return Optional.empty();
		}
	}

}
