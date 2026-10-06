package com.proctorlab.platform.identity;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.InstitutionRepository;

@RestController
@RequestMapping("/api")
class MeController {

	private final InstitutionRepository institutions;

	MeController(InstitutionRepository institutions) {
		this.institutions = institutions;
	}

	/** The signed-in user, as described by their access token, and their organization (none yet: a new account). */
	@GetMapping("/me")
	Me me(@AuthenticationPrincipal Jwt jwt) {
		String institution = CurrentTenant.of(jwt).orElse(null);
		Organization organization = institution == null ? null : institutions.findById(institution)
			.map(i -> new Organization(i.getId(), i.getName(), i.getType(), i.getPlan(), jwt.getSubject().equals(i.getOwnerId())))
			.orElse(null);
		return new Me(
			jwt.getSubject(),
			jwt.getClaimAsString("preferred_username"),
			jwt.getClaimAsString("name"),
			jwt.getClaimAsString("email"),
			institution,
			KeycloakRoles.of(jwt),
			organization);
	}

	record Me(String id, String username, @Nullable String name, @Nullable String email, @Nullable String institution,
			List<String> roles, @Nullable Organization organization) {
	}

	/**
	 * {@code type}: UNIVERSITY, COMPANY, CERTIFICATION or TRAINER; {@code plan}: CONTRACT or PAY_PER_SESSION; {@code owner}: this
	 * user created it and pays for it.
	 */
	record Organization(String id, String name, String type, String plan, boolean owner) {
	}

}
