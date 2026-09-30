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

	private static org.springframework.security.oauth2.jwt.Jwt token() {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
			return token.getToken();
		}
		throw new IllegalStateException("No signed-in user for this request");
	}

}
