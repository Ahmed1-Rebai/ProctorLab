package com.proctorlab.platform.identity;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.InstitutionRepository;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Keeps the {@code institutions} and {@code users} tables in step with Keycloak: the first request of
 * each user (after every restart) records their institution and profile.
 */
@Service
public class AccountProvisioning {

	private final InstitutionRepository institutions;

	private final UserAccountRepository users;

	private final Set<String> provisioned = ConcurrentHashMap.newKeySet();

	AccountProvisioning(InstitutionRepository institutions, UserAccountRepository users) {
		this.institutions = institutions;
		this.users = users;
	}

	@Transactional
	public void ensureProvisioned(Jwt jwt) {
		ensureProvisioned(jwt, false);
	}

	/** {@code organizationOptional}: an account without an organization yet is let through (it is then not recorded). */
	@Transactional
	public void ensureProvisioned(Jwt jwt, boolean organizationOptional) {
		if (organizationOptional && CurrentTenant.of(jwt).isEmpty()) {
			return;
		}
		String institution = CurrentTenant.of(jwt).orElseThrow(MissingInstitutionException::new);
		if (provisioned.contains(jwt.getSubject())) {
			return;
		}
		institutions.createIfAbsent(institution, displayName(institution));
		users.upsert(jwt.getSubject(), institution, jwt.getClaimAsString("preferred_username"),
				jwt.getClaimAsString("name"), jwt.getClaimAsString("email"));
		provisioned.add(jwt.getSubject());
	}

	/** "demo-university" becomes "Demo University" until an administrator renames it. */
	static String displayName(String slug) {
		return Arrays.stream(slug.split("[-_]+"))
			.filter(word -> !word.isEmpty())
			.map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
			.collect(Collectors.joining(" "));
	}

}
