package com.proctorlab.platform.storage;

import java.net.URI;
import java.time.Duration;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.storage.*}: where the S3 API is reached by the API ({@code endpoint}) and by
 * clients, which use the presigned links ({@code public-endpoint}); the bucket, how long evidence
 * photos are kept, and how long the archives of candidates' workspaces are (they are needed to grade
 * again). Past those periods the purge jobs delete them, and the storage's lifecycle rules do too.
 */
@ConfigurationProperties("proctorlab.storage")
public record StorageProperties(URI endpoint, @Nullable URI publicEndpoint, String region, String accessKey,
		String secretKey, String bucket, Duration evidenceRetention, Duration archiveRetention, Duration purgeInterval) {

	public StorageProperties {
		publicEndpoint = publicEndpoint == null ? endpoint : publicEndpoint;
		region = region == null ? "us-east-1" : region;
		evidenceRetention = evidenceRetention == null ? Duration.ofDays(30) : evidenceRetention;
		archiveRetention = archiveRetention == null ? Duration.ofDays(180) : archiveRetention;
		purgeInterval = purgeInterval == null ? Duration.ofHours(1) : purgeInterval;
	}

}
