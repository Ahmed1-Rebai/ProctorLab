package com.proctorlab.platform.tenancy;

import java.util.Collection;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The institution of the signed-in user, read from the {@code institutions} claim of the Keycloak token
 * (filled by a group-membership mapper: each institution is a Keycloak group).
 */
public final class CurrentTenant {

	public static final String CLAIM = "institutions";

	private CurrentTenant() {
	}

	public static Optional<String> of(Jwt jwt) {
		if (jwt.getClaims().get(CLAIM) instanceof Collection<?> groups && !groups.isEmpty()) {
			String group = groups.iterator().next().toString();
			return Optional.of(group.startsWith("/") ? group.substring(1) : group);
		}
		return Optional.empty();
	}

	public static Optional<String> fromSecurityContext() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken token) {
			return of(token.getToken());
		}
		return Optional.empty();
	}

}
