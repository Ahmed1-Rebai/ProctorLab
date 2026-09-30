package com.proctorlab.platform.storage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

/** Presigned links to the storage bucket: clients upload and download files directly. */
@Service
public class ObjectStorage {

	/**
	 * A link that accepts exactly one upload: the content type and size are part of the signature,
	 * so the client must send these headers and no more bytes.
	 */
	public record PresignedUpload(String url, Map<String, String> headers, Instant expiresAt) {
	}

	/** Evidence photos live under this prefix; the retention rule applies to it. */
	static final String EVIDENCE_PREFIX = "evidence/";

	private final S3Presigner presigner;

	private final String bucket;

	private final Clock clock;

	ObjectStorage(S3Presigner presigner, StorageProperties properties, Clock clock) {
		this.presigner = presigner;
		this.bucket = properties.bucket();
		this.clock = clock;
	}

	/** Where an evidence photo is stored: evidence/{institution}/{attempt}/{photo}.jpg */
	public static String evidenceKey(String institutionId, UUID attemptId, UUID evidenceId) {
		return EVIDENCE_PREFIX + institutionId + "/" + attemptId + "/" + evidenceId + ".jpg";
	}

	public PresignedUpload presignUpload(String key, String contentType, long size, Duration lifetime) {
		PresignedPutObjectRequest presigned = presigner.presignPutObject(request -> request
			.signatureDuration(lifetime)
			.putObjectRequest(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).contentLength(size).build()));
		return new PresignedUpload(presigned.url().toString(),
				Map.of("Content-Type", contentType, "Content-Length", Long.toString(size)), clock.instant().plus(lifetime));
	}

	public String presignDownload(String key, Duration lifetime) {
		return presigner.presignGetObject(request -> request
			.signatureDuration(lifetime)
			.getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build()))
			.url().toString();
	}

}
