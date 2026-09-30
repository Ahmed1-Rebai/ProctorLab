package com.proctorlab.platform.identity;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.tenancy.CurrentTenant;

@RestController
@RequestMapping("/api")
class MeController {

	/** The signed-in user, as described by their access token. */
	@GetMapping("/me")
	Me me(@AuthenticationPrincipal Jwt jwt) {
		return new Me(
			jwt.getSubject(),
			jwt.getClaimAsString("preferred_username"),
			jwt.getClaimAsString("name"),
			jwt.getClaimAsString("email"),
			CurrentTenant.of(jwt).orElse(null),
			KeycloakRoles.of(jwt));
	}

	record Me(String id, String username, @Nullable String name, @Nullable String email, @Nullable String institution,
			List<String> roles) {
	}

}
