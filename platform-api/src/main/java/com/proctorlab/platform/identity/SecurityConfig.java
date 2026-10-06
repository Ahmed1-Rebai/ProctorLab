package com.proctorlab.platform.identity;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * The API is a stateless OAuth2 resource server accepting two kinds of bearer tokens: Keycloak
 * tokens (people using the web app) and tokens issued by the API itself: the Secure Client's, which only open
 * the exam-taking endpoints, and a phone's check-in token, which only opens /api/mobile-checkin/**.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

	static final String SECURE_CLIENT_AUTHORITY = "CLIENT_secure";

	/** A phone doing a candidate's check-in: it only reaches /api/mobile-checkin/**. */
	static final String MOBILE_AUTHORITY = "CLIENT_mobile";

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, BearerTokens bearerTokens) throws Exception {
		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health/**", "/actuator/prometheus", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
				// WebSocket handshakes carry no header: the token is checked on the STOMP CONNECT frame.
				.requestMatchers("/ws", "/ws/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/client/tokens").permitAll()
				// The phone opens its check-in with the code or the QR link's secret, without signing in.
				.requestMatchers(HttpMethod.POST, "/api/mobile-checkin/sessions").permitAll()
				.requestMatchers("/api/mobile-checkin/**").hasAuthority(MOBILE_AUTHORITY)
				// A certificate's verification page and PDF: public, for whoever the holder gives its ID to.
				.requestMatchers(HttpMethod.GET, "/api/certificates/*", "/api/certificates/*/pdf").permitAll()
				// The price list and its calculator, on the public pricing page.
				.requestMatchers(HttpMethod.GET, "/api/pricing").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/pricing/estimate").permitAll()
				.requestMatchers("/api/client/**", "/api/attempts/**").access(withoutAny(MOBILE_AUTHORITY))
				.anyRequest().access(withoutAny(SECURE_CLIENT_AUTHORITY, MOBILE_AUTHORITY)))
			.oauth2ResourceServer(oauth2 -> oauth2.authenticationManagerResolver(bearerTokens.resolver()))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable);
		return http.build();
	}

	/**
	 * Signed in, with none of these client authorities: the exam endpoints refuse a phone's token, and everything outside them
	 * also refuses a Secure Client token.
	 */
	private static AuthorizationManager<RequestAuthorizationContext> withoutAny(String... refused) {
		java.util.Set<String> forbidden = java.util.Set.of(refused);
		return (authentication, context) -> {
			Authentication auth = authentication.get();
			boolean allowed = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
					&& auth.getAuthorities().stream().noneMatch(a -> forbidden.contains(a.getAuthority()));
			return new AuthorizationDecision(allowed);
		};
	}

}
