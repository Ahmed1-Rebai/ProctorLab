package com.proctorlab.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.LifecycleRule;

import com.proctorlab.platform.ApiTestSupport;

class StorageTests extends ApiTestSupport {

	@Autowired
	BucketSetup bucketSetup;

	@Autowired
	S3Client s3;

	@Autowired
	StorageProperties properties;

	@Test
	void evidencePhotosExpireAfterThirtyDays() {
		bucketSetup.setUp(); // idempotent: the same as at startup
		LifecycleRule rule = s3.getBucketLifecycleConfiguration(request -> request.bucket(properties.bucket())).rules().getFirst();
		assertThat(rule.filter().prefix()).isEqualTo("evidence/");
		assertThat(rule.expiration().days()).isEqualTo(30);
		assertThat(rule.statusAsString()).isEqualTo("Enabled");
	}

	@Test
	void evidenceKeysKeepInstitutionsApart() {
		var attempt = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
		var photo = java.util.UUID.fromString("00000000-0000-0000-0000-000000000002");
		assertThat(ObjectStorage.evidenceKey("demo-university", attempt, photo))
			.isEqualTo("evidence/demo-university/00000000-0000-0000-0000-000000000001/00000000-0000-0000-0000-000000000002.jpg");
	}

}
