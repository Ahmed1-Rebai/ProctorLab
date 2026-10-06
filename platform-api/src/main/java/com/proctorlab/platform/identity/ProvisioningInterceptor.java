package com.proctorlab.platform.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;

/** Runs before every /api controller call, once the token has been validated. */
class ProvisioningInterceptor implements HandlerInterceptor {

	private final AccountProvisioning provisioning;

	ProvisioningInterceptor(AccountProvisioning provisioning) {
		this.provisioning = provisioning;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
			// A new account has no organization yet: it may only see who it is and create one (or join the one that invited it).
			String path = request.getRequestURI();
			boolean beforeOrganization = path.equals("/api/me") || path.startsWith("/api/onboarding");
			provisioning.ensureProvisioned(token.getToken(), beforeOrganization);
		}
		return true;
	}

}
