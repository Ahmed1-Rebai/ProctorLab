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
			provisioning.ensureProvisioned(token.getToken());
		}
		return true;
	}

}
