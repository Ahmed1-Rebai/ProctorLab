package com.proctorlab.gateway;

import java.util.Base64;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.workspaces.*}: the secret that signs workspace tokens (shared with the API) and
 * where a workspace is reached. {@code upstream} is a URL template, {@code {wid}} being the workspace
 * id from the path: each workspace is a container named {@code ws-<id>}, on a Docker network the
 * runner shares with the gateway. {@code gatewayUrl}, when set, is the workspace gateway this gateway
 * hands {@code /workspaces/**} to (empty: this gateway serves workspaces itself).
 */
@ConfigurationProperties("proctorlab.workspaces")
public record WorkspaceProperties(String tokenSecret, String upstream, String gatewayUrl) {

	public WorkspaceProperties {
		upstream = upstream == null || upstream.isBlank() ? "http://ws-{wid}:8080" : upstream;
	}

	byte[] secret() {
		return Base64.getDecoder().decode(tokenSecret);
	}

}
