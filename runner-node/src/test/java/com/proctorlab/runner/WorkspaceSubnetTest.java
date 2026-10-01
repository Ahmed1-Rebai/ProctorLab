package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class WorkspaceSubnetTest {

	@Test
	void everySubnetIsASmallBlockInsideThePool() {
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 2000; i++) {
			String subnet = DockerWorkspaces.randomSubnet("10.213.0.0/16");
			assertThat(subnet).matches("10\\.213\\.\\d{1,3}\\.\\d{1,3}/29");
			int last = Integer.parseInt(subnet.split("[./]")[3]);
			assertThat(last % 8).as("aligned on a /29: " + subnet).isZero();
			seen.add(subnet);
		}
		// 8192 blocks: 2000 draws spread widely (not one or two fixed ones).
		assertThat(seen.size()).isGreaterThan(1500);
	}

	@Test
	void aSmallPoolIsUsedWholeAndAnythingSmallerThanABlockIsRefused() {
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			seen.add(DockerWorkspaces.randomSubnet("192.168.7.0/27"));
		}
		assertThat(seen).containsExactlyInAnyOrder("192.168.7.0/29", "192.168.7.8/29", "192.168.7.16/29", "192.168.7.24/29");
		assertThatThrownBy(() -> DockerWorkspaces.randomSubnet("192.168.7.0/30")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theDefaultPoolIsConfigured() {
		assertThat(new RunnerProperties(null, null, null, null, null, null, null, null, null).workspace().networkPool()).isEqualTo("10.213.0.0/16");
	}

}
