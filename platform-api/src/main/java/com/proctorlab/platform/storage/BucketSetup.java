package com.proctorlab.platform.storage;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketLifecycleConfiguration;
import software.amazon.awssdk.services.s3.model.ExpirationStatus;
import software.amazon.awssdk.services.s3.model.LifecycleRule;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/**
 * Creates the bucket if needed and sets its retention: evidence photos expire after the retention
 * period (30 days by default). Runs in the background at startup, and keeps retrying while the
 * storage is unreachable, so the API starts without it.
 */
@Component
class BucketSetup {

	private static final Logger log = LoggerFactory.getLogger(BucketSetup.class);

	private static final Duration RETRY = Duration.ofSeconds(15);

	private final S3Client s3;

	private final StorageProperties properties;

	private volatile boolean ready;

	BucketSetup(S3Client s3, StorageProperties properties) {
		this.s3 = s3;
		this.properties = properties;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onStartup() {
		Thread.ofVirtual().name("bucket-setup").start(() -> {
			while (!ready && !Thread.currentThread().isInterrupted()) {
				try {
					setUp();
				}
				catch (SdkException e) {
					log.warn("Object storage not ready ({}); retrying in {} s", e.getMessage(), RETRY.toSeconds());
					sleep();
				}
			}
		});
	}

	/** Idempotent: safe to run on every start. */
	void setUp() {
		String bucket = properties.bucket();
		try {
			s3.headBucket(request -> request.bucket(bucket));
		}
		catch (NoSuchBucketException e) {
			s3.createBucket(request -> request.bucket(bucket));
			log.info("Created bucket {}", bucket);
		}
		int days = (int) Math.max(1, properties.evidenceRetention().toDays());
		int archiveDays = (int) Math.max(1, properties.archiveRetention().toDays());
		// The purge jobs delete them too: the rules are a second line, in case a job did not run.
		s3.putBucketLifecycleConfiguration(request -> request.bucket(bucket).lifecycleConfiguration(BucketLifecycleConfiguration.builder()
			.rules(LifecycleRule.builder()
				.id("expire-evidence")
				.filter(filter -> filter.prefix(ObjectStorage.EVIDENCE_PREFIX))
				.status(ExpirationStatus.ENABLED)
				.expiration(expiration -> expiration.days(days))
				.build(),
				LifecycleRule.builder()
				.id("expire-workspace-archives")
				.filter(filter -> filter.prefix(ObjectStorage.ARCHIVE_PREFIX))
				.status(ExpirationStatus.ENABLED)
				.expiration(expiration -> expiration.days(archiveDays))
				.build())
			.build()));
		ready = true;
		log.info("Bucket {} ready: evidence photos expire after {} days, workspace archives after {}", bucket, days, archiveDays);
	}

	boolean isReady() {
		return ready;
	}

	private static void sleep() {
		try {
			Thread.sleep(RETRY);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
