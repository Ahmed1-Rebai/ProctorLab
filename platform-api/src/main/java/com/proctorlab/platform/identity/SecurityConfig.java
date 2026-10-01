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
 * tokens (people using the web app) and Secure Client tokens issued by the API itself. Secure
 * Client tokens only open the exam-taking endpoints.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

	static final String SECURE_CLIENT_AUTHORITY = "CLIENT_secure";

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, BearerTokens bearerTokens) throws Exception {
		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health/**", "/actuator/prometheus", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
				// WebSocket handshakes carry no header: the token is checked on the STOMP CONNECT frame.
				.requestMatchers("/ws", "/ws/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/client/tokens").permitAll()
				.requestMatchers("/api/client/**", "/api/attempts/**").authenticated()
				.anyRequest().access(signedInWithoutSecureClientToken()))
			.oauth2ResourceServer(oauth2 -> oauth2.authenticationManagerResolver(bearerTokens.resolver()))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable);
		return http.build();
	}

	/** Everything outside the exam endpoints needs a signed-in person, and not a Secure Client token. */
	private static AuthorizationManager<RequestAuthorizationContext> signedInWithoutSecureClientToken() {
		return (authentication, context) -> {
			Authentication auth = authentication.get();
			boolean allowed = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
					&& auth.getAuthorities().stream().noneMatch(a -> SECURE_CLIENT_AUTHORITY.equals(a.getAuthority()));
			return new AuthorizationDecision(allowed);
		};
	}

}
