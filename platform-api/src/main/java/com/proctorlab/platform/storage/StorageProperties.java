package com.proctorlab.platform.storage;

import java.net.URI;
import java.time.Duration;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.storage.*}: where the S3 API is reached by the API ({@code endpoint}) and by
 * clients, which use the presigned links ({@code public-endpoint}); the bucket, and how long
 * evidence photos are kept.
 */
@ConfigurationProperties("proctorlab.storage")
public record StorageProperties(URI endpoint, @Nullable URI publicEndpoint, String region, String accessKey,
		String secretKey, String bucket, Duration evidenceRetention) {

	public StorageProperties {
		publicEndpoint = publicEndpoint == null ? endpoint : publicEndpoint;
		region = region == null ? "us-east-1" : region;
		evidenceRetention = evidenceRetention == null ? Duration.ofDays(30) : evidenceRetention;
	}

}
