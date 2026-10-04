package com.proctorlab.platform.storage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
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

	/** The archives of candidates' workspaces (written by the Runner Node). */
	static final String ARCHIVE_PREFIX = "workspaces/";

	private final S3Presigner presigner;

	private final S3Client s3;

	private final String bucket;

	private final Clock clock;

	ObjectStorage(S3Presigner presigner, S3Client s3, StorageProperties properties, Clock clock) {
		this.presigner = presigner;
		this.s3 = s3;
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

	/** Where a question's picture is stored: exam-images/{institution}/{exam}/{image} */
	public static String examImageKey(String institutionId, UUID examId, UUID imageId) {
		return "exam-images/" + institutionId + "/" + examId + "/" + imageId;
	}

	/** Stores small content directly (a question's picture), replacing what was there. */
	public void put(String key, byte[] bytes, String contentType) {
		s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).contentLength((long) bytes.length).build(),
				software.amazon.awssdk.core.sync.RequestBody.fromBytes(bytes));
	}

	/** Deletes the object; nothing happens when it is not there. */
	public void delete(String key) {
		s3.deleteObject(request -> request.bucket(bucket).key(key));
	}

	/** The object's content, or empty when there is none or it is bigger than {@code maxBytes}. */
	public java.util.Optional<byte[]> read(String key, long maxBytes) {
		try {
			var response = s3.getObject(request -> request.bucket(bucket).key(key));
			if (response.response().contentLength() != null && response.response().contentLength() > maxBytes) {
				response.abort();
				return java.util.Optional.empty();
			}
			try (response) {
				return java.util.Optional.of(response.readAllBytes());
			}
		}
		catch (NoSuchKeyException e) {
			return java.util.Optional.empty();
		}
		catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	public String presignDownload(String key, Duration lifetime) {
		return presigner.presignGetObject(request -> request
			.signatureDuration(lifetime)
			.getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build()))
			.url().toString();
	}

}
