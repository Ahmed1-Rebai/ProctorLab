package com.proctorlab.platform.tenancy;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.stereotype.Component;

/**
 * Tells Hibernate which institution the current request belongs to. Hibernate adds
 * {@code institution_id = ?} to every query on entities with a {@code @TenantId} field
 * and fills that field on insert.
 */
@Component
class TenantIdentifierResolver implements CurrentTenantIdentifierResolver<String> {

	/** Used when no user is signed in (startup, background jobs): matches no institution. */
	static final String NO_TENANT = "";

	@Override
	public String resolveCurrentTenantIdentifier() {
		return CurrentTenant.fromSecurityContext().orElse(NO_TENANT);
	}

	@Override
	public boolean validateExistingCurrentSessions() {
		return false;
	}

}
