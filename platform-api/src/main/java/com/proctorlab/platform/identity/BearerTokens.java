package com.proctorlab.platform.identity;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.nimbusds.jwt.JWTParser;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.stereotype.Component;

/**
 * Checks bearer tokens of both kinds: Keycloak tokens (people using the web app) and Secure Client
 * tokens issued by the API, chosen by their issuer. Used for HTTP requests and for WebSocket
 * connections alike.
 *
 * <p>Keycloak tokens are checked by the decoder Spring Boot builds from
 * {@code spring.security.oauth2.resourceserver.jwt.*}: from the issuer's discovery document by
 * default (fetched on first use, so the API starts before Keycloak), or from {@code jwk-set-uri}
 * when Keycloak is reached at another address than the public one (inside Docker).
 */
@Component
public class BearerTokens {

	private final Map<String, AuthenticationManager> byIssuer;

	BearerTokens(ClientTokens clientTokens, JwtDecoder keycloak,
			@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String keycloakIssuer) {
		this.byIssuer = Map.of(
				keycloakIssuer, manager(keycloak),
				ClientTokens.ISSUER, manager(clientTokens.decoder()));
	}

	AuthenticationManagerResolver<HttpServletRequest> resolver() {
		return new JwtIssuerAuthenticationManagerResolver(byIssuer::get);
	}

	/** The authentication of a raw token, e.g. from a STOMP CONNECT frame. */
	public Authentication authenticate(String token) {
		String issuer;
		try {
			// Read without checking, only to choose who checks it.
			issuer = JWTParser.parse(token).getJWTClaimsSet().getIssuer();
		}
		catch (ParseException e) {
			throw new InvalidBearerTokenException("Not a JWT");
		}
		AuthenticationManager manager = issuer == null ? null : byIssuer.get(issuer);
		if (manager == null) {
			throw new InvalidBearerTokenException("Unknown token issuer");
		}
		return manager.authenticate(new BearerTokenAuthenticationToken(token));
	}

	private static AuthenticationManager manager(JwtDecoder decoder) {
		JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
		provider.setJwtAuthenticationConverter(authoritiesConverter());
		return new ProviderManager(provider);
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
