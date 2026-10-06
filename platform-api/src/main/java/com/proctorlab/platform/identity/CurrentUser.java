package com.proctorlab.platform.identity;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Id (Keycloak subject) and email of the user behind the current request. */
public final class CurrentUser {

	private CurrentUser() {
	}

	public static String id() {
		return token().getSubject();
	}

	/** Email address from the token, in lower case (candidates are invited by email). */
	public static String email() {
		String email = token().getClaimAsString("email");
		return email == null ? "" : email.toLowerCase(java.util.Locale.ROOT);
	}

	/** The account's user name (with sign-up, its email). */
	public static String username() {
		String username = token().getClaimAsString("preferred_username");
		return username != null ? username : id();
	}

	/** Full name from the token, or the username when there is none. */
	public static String displayName() {
		String name = token().getClaimAsString("name");
		return name != null ? name : token().getClaimAsString("preferred_username");
	}

	/** True when the request comes from the ProctorLab Secure Client (a client token). */
	public static boolean isSecureClient() {
		return ClientTokens.SECURE.equals(token().getClaimAsString(ClientTokens.CLIENT_CLAIM));
	}

	/** The attempt whose check-in a phone's token may do; empty for every other token. */
	public static java.util.Optional<java.util.UUID> mobileAttemptId() {
		if (!ClientTokens.MOBILE.equals(token().getClaimAsString(ClientTokens.CLIENT_CLAIM))) {
			return java.util.Optional.empty();
		}
		String attempt = token().getClaimAsString(ClientTokens.ATTEMPT_CLAIM);
		return attempt == null ? java.util.Optional.empty() : java.util.Optional.of(java.util.UUID.fromString(attempt));
	}

	/** The session a Secure Client token was issued for; empty for Keycloak tokens. */
	public static java.util.Optional<java.util.UUID> clientSessionId() {
		String sid = token().getClaimAsString(ClientTokens.SESSION_CLAIM);
		return sid == null ? java.util.Optional.empty() : java.util.Optional.of(java.util.UUID.fromString(sid));
	}

	/** Claims copied into a Secure Client token so it identifies the same person. */
	public static java.util.Map<String, Object> identityClaims() {
		var jwt = token();
		var claims = new java.util.HashMap<String, Object>();
		for (String name : java.util.List.of("preferred_username", "name", "email", "institutions", "realm_access")) {
			Object value = jwt.getClaims().get(name);
			if (value != null) {
				claims.put(name, value);
			}
		}
		return claims;
	}

	private static org.springframework.security.oauth2.jwt.Jwt token() {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
			return token.getToken();
		}
		throw new IllegalStateException("No signed-in user for this request");
	}

}
