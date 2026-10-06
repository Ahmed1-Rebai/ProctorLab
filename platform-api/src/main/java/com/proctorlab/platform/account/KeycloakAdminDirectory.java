package com.proctorlab.platform.account;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Keycloak's admin REST API, as the API's own service account ({@code platform-api}, a confidential client allowed to manage
 * users and groups of this realm only). Its token is kept until shortly before it expires.
 */
@Component
class KeycloakAdminDirectory implements IdentityDirectory {

	private final RestClient http;

	private final String realm;

	private final String clientId;

	private final String clientSecret;

	private final Clock clock;

	private String token;

	private Instant tokenExpires = Instant.EPOCH;

	KeycloakAdminDirectory(Clock clock, @Value("${proctorlab.keycloak.url}") String url,
			@Value("${proctorlab.keycloak.realm}") String realm, @Value("${proctorlab.keycloak.client-id}") String clientId,
			@Value("${proctorlab.keycloak.client-secret}") String clientSecret) {
		this.http = RestClient.builder().baseUrl(url).build();
		this.realm = realm;
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.clock = clock;
	}

	private synchronized String token() {
		if (token == null || clock.instant().isAfter(tokenExpires)) {
			MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
			form.add("grant_type", "client_credentials");
			form.add("client_id", clientId);
			form.add("client_secret", clientSecret);
			Map<?, ?> answer = http.post().uri("/realms/{realm}/protocol/openid-connect/token", realm)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
			token = (String) answer.get("access_token");
			long seconds = ((Number) answer.get("expires_in")).longValue();
			tokenExpires = clock.instant().plusSeconds(Math.max(10, seconds - 30));
		}
		return token;
	}

	private List<Map<String, Object>> groupsNamed(String name) {
		List<Map<String, Object>> found = http.get().uri("/admin/realms/{realm}/groups?search={name}&exact=true&briefRepresentation=true", realm, name)
			.header("Authorization", "Bearer " + token()).retrieve().body(new org.springframework.core.ParameterizedTypeReference<>() {
			});
		return found == null ? List.of() : found.stream().filter(g -> name.equals(g.get("name"))).toList();
	}

	@Override
	public boolean groupExists(String name) {
		return !groupsNamed(name).isEmpty();
	}

	@Override
	public synchronized String ensureGroup(String name) {
		List<Map<String, Object>> existing = groupsNamed(name);
		if (!existing.isEmpty()) {
			return (String) existing.getFirst().get("id");
		}
		http.post().uri("/admin/realms/{realm}/groups", realm).header("Authorization", "Bearer " + token())
			.contentType(MediaType.APPLICATION_JSON).body(Map.of("name", name)).retrieve().toBodilessEntity();
		return (String) groupsNamed(name).getFirst().get("id");
	}

	@Override
	public void addToGroup(String userId, String groupId) {
		http.put().uri("/admin/realms/{realm}/users/{user}/groups/{group}", realm, userId, groupId)
			.header("Authorization", "Bearer " + token()).retrieve().toBodilessEntity();
	}

	@Override
	public void grantRealmRoles(String userId, List<String> roles) {
		List<Object> representations = new java.util.ArrayList<>();
		for (String role : roles) {
			representations.add(http.get().uri("/admin/realms/{realm}/roles/{role}", realm, role)
				.header("Authorization", "Bearer " + token()).retrieve().body(Map.class));
		}
		http.post().uri("/admin/realms/{realm}/users/{user}/role-mappings/realm", realm, userId)
			.header("Authorization", "Bearer " + token()).contentType(MediaType.APPLICATION_JSON).body(representations)
			.retrieve().toBodilessEntity();
	}

}
