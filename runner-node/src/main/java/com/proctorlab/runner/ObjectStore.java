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

	/** Downloads the object to a new temporary file (which the caller deletes). */
	Path download(String key) throws java.io.IOException {
		Path file = java.nio.file.Files.createTempFile("archive-", ".tar.gz");
		java.nio.file.Files.delete(file); // getObject wants to create it
		try {
			s3.getObject(request -> request.bucket(bucket).key(key), file);
		}
		catch (RuntimeException e) {
			java.nio.file.Files.deleteIfExists(file);
			throw e;
		}
		return file;
	}

	/** Stores the file under {@code key}, replacing what was there. */
	void put(String key, Path file) {
		s3.putObject(request -> request.bucket(bucket).key(key).contentType("application/gzip"), RequestBody.fromFile(file));
	}

}
