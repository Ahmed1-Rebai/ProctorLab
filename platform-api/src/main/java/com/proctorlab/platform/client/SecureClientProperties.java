package com.proctorlab.platform.client;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.secure-client.*}: how long a launch link stays valid, and the programs the
 * Secure Client refuses to run alongside.
 */
@ConfigurationProperties("proctorlab.secure-client")
public record SecureClientProperties(Duration ticketLifetime, List<String> blockedApps) {

	public SecureClientProperties {
		ticketLifetime = ticketLifetime == null ? Duration.ofSeconds(60) : ticketLifetime;
		blockedApps = blockedApps == null ? List.of() : List.copyOf(blockedApps);
	}

}
