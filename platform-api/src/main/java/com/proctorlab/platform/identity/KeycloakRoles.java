package com.proctorlab.platform.identity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.oauth2.jwt.Jwt;

/** Reads ProctorLab's roles from the {@code realm_access.roles} claim of a Keycloak token. */
final class KeycloakRoles {

	static final Set<String> APPLICATION_ROLES = Set.of("admin", "teacher", "proctor", "student");

	private KeycloakRoles() {
	}

	static List<String> of(Jwt jwt) {
		Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
		if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
			return List.of();
		}
		return roles.stream()
			.map(Object::toString)
			.filter(APPLICATION_ROLES::contains)
			.sorted()
			.toList();
	}

}
