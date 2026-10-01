package com.proctorlab.gateway;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(WorkspaceProperties.class)
class GatewayConfig {

	/**
	 * The routes. The public gateway ({@code api-url} set) forwards the API, and hands workspaces to the workspace
	 * gateway ({@code workspaces.gateway-url}) without looking at them. The workspace gateway ({@code api-url}
	 * empty, profile "workspaces") is the only part attached to candidates' networks: it has no API route, so what
	 * a candidate's editor can reach is a proxy that serves workspaces to holders of a token, and nothing else.
	 * With neither set (development) one gateway does both.
	 */
	@Bean
	RouteLocator routes(RouteLocatorBuilder builder, WorkspaceGatewayFilter workspaces, WorkspaceProperties properties,
			@Value("${proctorlab.gateway.api-url:}") String apiUrl) {
		RouteLocatorBuilder.Builder routes = builder.routes();
		if (!apiUrl.isBlank()) {
			routes.route("platform-api", route -> route.path("/api/**", "/ws/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").uri(apiUrl));
		}
		if (properties.gatewayUrl() != null && !properties.gatewayUrl().isBlank()) {
			// The Host header stays the public one: the editor compares it with the page's origin.
			routes.route("workspaces", route -> route.path("/workspaces/**").filters(filters -> filters.preserveHostHeader()).uri(properties.gatewayUrl()));
		}
		else {
			// No fixed destination: the filter checks the token and chooses the container.
			routes.route("workspaces", route -> route.path("/workspaces/**")
				.filters(filters -> filters.preserveHostHeader().filter(workspaces, WorkspaceGatewayFilter.ORDER))
				.uri("http://workspaces.invalid"));
		}
		return routes.build();
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
