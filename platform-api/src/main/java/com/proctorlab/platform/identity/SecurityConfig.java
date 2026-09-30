package com.proctorlab.platform.identity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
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

	/**
	 * Keycloak tokens are checked by the decoder Spring Boot builds from
	 * {@code spring.security.oauth2.resourceserver.jwt.*}: from the issuer's discovery document by
	 * default (fetched on first use, so the API starts before Keycloak), or from {@code jwk-set-uri}
	 * when Keycloak is reached at another address than the public one (inside Docker).
	 */
	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, ClientTokens clientTokens, JwtDecoder keycloak,
			@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String keycloakIssuer) throws Exception {
		Map<String, AuthenticationManager> byIssuer = Map.of(
				keycloakIssuer, manager(keycloak),
				ClientTokens.ISSUER, manager(clientTokens.decoder()));

		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/client/tokens").permitAll()
				.requestMatchers("/api/client/**", "/api/attempts/**").authenticated()
				.anyRequest().access(signedInWithoutSecureClientToken()))
			.oauth2ResourceServer(oauth2 -> oauth2.authenticationManagerResolver(
					new JwtIssuerAuthenticationManagerResolver(byIssuer::get)))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable);
		return http.build();
	}

	private static AuthenticationManager manager(JwtDecoder decoder) {
		JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
		provider.setJwtAuthenticationConverter(authoritiesConverter());
		return new ProviderManager(provider);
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

	/**
	 * Maps Keycloak realm roles (teacher, proctor, …) to ROLE_teacher, ROLE_proctor, …, and marks
	 * Secure Client tokens with CLIENT_secure.
	 */
	private static JwtAuthenticationConverter authoritiesConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setPrincipalClaimName("preferred_username");
		converter.setJwtGrantedAuthoritiesConverter(jwt -> {
			Collection<GrantedAuthority> authorities = new ArrayList<>(KeycloakRoles.of(jwt).stream()
				.<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
				.toList());
			String client = jwt.getClaimAsString(ClientTokens.CLIENT_CLAIM);
			if (client != null) {
				authorities.add(new SimpleGrantedAuthority("CLIENT_" + client));
			}
			return List.copyOf(authorities);
		});
		return converter;
	}

}
