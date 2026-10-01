package com.proctorlab.gateway;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(WorkspaceProperties.class)
class GatewayConfig {

	/**
	 * Workspaces: the route has no fixed destination; {@link WorkspaceGatewayFilter} checks the token
	 * and chooses the container.
	 */
	@Bean
	RouteLocator workspaceRoutes(RouteLocatorBuilder builder, WorkspaceGatewayFilter workspaces) {
		return builder.routes()
			.route("workspaces", route -> route.path("/workspaces/**")
				.filters(filters -> filters.preserveHostHeader().filter(workspaces, WorkspaceGatewayFilter.ORDER))
				.uri("http://workspaces.invalid"))
			.build();
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
