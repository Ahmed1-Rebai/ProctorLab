package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.model.Network;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * A gateway that was restarted comes back with its own network only: the runner must put it back on the networks of
 * the running workspaces. Needs a Docker Engine and an image, so it only runs when {@code PROCTORLAB_TEST_IMAGES} is set.
 */
@EnabledIfEnvironmentVariable(named = "PROCTORLAB_TEST_IMAGES", matches = ".+")
class GatewayReconnectDockerTest {

	@Test
	void aRestartedGatewayIsAttachedToTheRunningWorkspacesAgain() throws Exception {
		String image = System.getenv("PROCTORLAB_TEST_IMAGES").split(",")[0].split("=", 2)[1];
		String gateway = "plt-test-gateway-" + UUID.randomUUID();
		RunnerProperties properties = new RunnerProperties(null, null, null, null, null, gateway, null, null, null);
		DockerClient docker = new RunnerConfig().dockerClient(properties);
		DockerWorkspaces workspaces = new DockerWorkspaces(docker, properties);
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		try {
			docker.createContainerCmd(image).withName(gateway).withEntrypoint("sleep", "300").exec();
			docker.startContainerCmd(gateway).exec();
			for (UUID id : new UUID[] { first, second }) {
				docker.createNetworkCmd().withName(DockerWorkspaces.networkName(id)).withInternal(true)
					.withIpam(new Network.Ipam().withConfig(new Network.Ipam.Config().withSubnet(DockerWorkspaces.randomSubnet("10.214.0.0/16"))))
					.withLabels(java.util.Map.of("proctorlab.role", "workspace", "proctorlab.workspace", id.toString())).exec();
			}
			assertThat(workspaces.reconnectGateway()).as("attached the first time (and to any other workspace network of this machine)").isGreaterThanOrEqualTo(2);
			assertThat(networksOf(docker, gateway)).contains(DockerWorkspaces.networkName(first), DockerWorkspaces.networkName(second));
			assertThat(workspaces.reconnectGateway()).as("nothing to do when it is attached").isZero();

			// What a restart does: the gateway is back on its own network only.
			docker.disconnectFromNetworkCmd().withNetworkId(DockerWorkspaces.networkName(first)).withContainerId(gateway).withForce(true).exec();
			assertThat(workspaces.reconnectGateway()).isEqualTo(1);
			assertThat(networksOf(docker, gateway)).contains(DockerWorkspaces.networkName(first), DockerWorkspaces.networkName(second));
		}
		finally {
			docker.removeContainerCmd(gateway).withForce(true).exec();
			for (UUID id : new UUID[] { first, second }) {
				try {
					docker.removeNetworkCmd(DockerWorkspaces.networkName(id)).exec();
				}
				catch (RuntimeException gone) {
					// already removed
				}
			}
			docker.close();
		}
	}

	private static java.util.Set<String> networksOf(DockerClient docker, String container) {
		return docker.inspectContainerCmd(container).exec().getNetworkSettings().getNetworks().keySet();
	}

}
