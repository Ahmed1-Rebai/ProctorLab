package com.proctorlab.runner;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** Workspace archives in the object storage. */
@Component
class ObjectStore {

	private final S3Client s3;

	private final String bucket;

	ObjectStore(S3Client s3, RunnerProperties properties) {
		this.s3 = s3;
		this.bucket = properties.storage().bucket();
	}

	/** Stores the file under {@code key}, replacing what was there. */
	void put(String key, Path file) {
		s3.putObject(request -> request.bucket(bucket).key(key).contentType("application/gzip"), RequestBody.fromFile(file));
	}

}
