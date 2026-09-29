package com.proctorlab.platform.identity;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Id (Keycloak subject) of the user behind the current request. */
public final class CurrentUser {

	private CurrentUser() {
	}

	public static String id() {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
			return token.getToken().getSubject();
		}
		throw new IllegalStateException("No signed-in user for this request");
	}

}
