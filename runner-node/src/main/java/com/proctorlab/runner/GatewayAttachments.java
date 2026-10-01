package com.proctorlab.runner;

import java.time.Duration;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the gateway attached to the networks of the running workspaces, whatever happened to the gateway, and removes what
 * workspaces that are gone for good left behind.
 */
@Component
class GatewayAttachments {

	private final DockerWorkspaces workspaces;

	GatewayAttachments(DockerWorkspaces workspaces) {
		this.workspaces = workspaces;
	}

	@Scheduled(initialDelay = 5_000, fixedDelayString = "${proctorlab.runner.gateway-check-interval:10s}")
	void reconnect() {
		try {
			workspaces.reconnectGateway();
		}
		catch (RuntimeException e) {
			// the Docker Engine was busy: the next round tries again
		}
	}

	@Scheduled(initialDelay = 60_000, fixedDelayString = "${proctorlab.runner.cleanup-interval:1m}")
	void sweep() {
		try {
			workspaces.sweepLeftovers(Duration.ofMinutes(5));
		}
		catch (RuntimeException e) {
			// the Docker Engine was busy: the next round tries again
		}
	}

}
