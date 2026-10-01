package com.proctorlab.platform.workspace;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.workspaces.*}. {@code capacity} is how many workspaces (IDE containers) may exist
 * at once on the runner's machine; each is light, so a few dozen fit where a dedicated 1 CPU / 2 GB
 * container per candidate would not. Running code is limited by the runner's pool, not by this.
 */
@ConfigurationProperties("proctorlab.workspaces")
public record WorkspaceProperties(String tokenSecret, int capacity, Duration autosaveInterval, Duration tokenLifetime,
		Duration runTimeout, int runQueueLimit, Duration runCooldown, Duration prewarmLead, Duration warmLifetime,
		Duration provisionTimeout, Duration runQueueAllowance) {

	public WorkspaceProperties {
		capacity = capacity <= 0 ? 30 : capacity;
		autosaveInterval = autosaveInterval == null ? Duration.ofMinutes(5) : autosaveInterval;
		tokenLifetime = tokenLifetime == null ? Duration.ofHours(6) : tokenLifetime;
		runTimeout = runTimeout == null ? Duration.ofSeconds(60) : runTimeout;
		runQueueLimit = runQueueLimit <= 0 ? 200 : runQueueLimit;
		runCooldown = runCooldown == null ? Duration.ofSeconds(2) : runCooldown;
		prewarmLead = prewarmLead == null ? Duration.ofMinutes(15) : prewarmLead;
		warmLifetime = warmLifetime == null ? Duration.ofHours(3) : warmLifetime;
		provisionTimeout = provisionTimeout == null ? Duration.ofMinutes(3) : provisionTimeout;
		runQueueAllowance = runQueueAllowance == null ? Duration.ofMinutes(10) : runQueueAllowance;
	}

}
