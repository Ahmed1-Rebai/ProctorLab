package com.proctorlab.platform.proctoring;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** JSON shapes of the proctoring API. */
public final class ProctoringApi {

	private ProctoringApi() {
	}

	/** Header carrying a batch's signature: {@code sha256=} and the HMAC-SHA256 of the body, in hex. */
	public static final String SIGNATURE_HEADER = "X-ProctorLab-Signature";

	/**
	 * Returned when the Secure Client starts monitoring: the key to sign batches with (Base64), valid
	 * for this epoch only, and how often to check the computer and send a heartbeat.
	 */
	public record MonitoringSession(int epoch, String key, int checkSeconds, int heartbeatSeconds) {
	}

	/**
	 * A signed batch of events. Every batch is also a heartbeat, so it may have no events. Batch
	 * numbers go up by one; a batch sent again (a retry) is accepted once.
	 */
	public record EventBatch(
			@Min(1) int epoch,
			@Min(1) long seq,
			@NotNull Instant sentAt,
			@NotNull @Size(max = 100) List<@Valid @NotNull ClientEvent> events) {
	}

	public record ClientEvent(
			@NotNull ProctoringEventType type,
			@NotNull Instant at,
			@Nullable @Size(max = 20) Map<String, Object> data,
			/** A photo uploaded for this event (see EvidenceUploadRequest). */
			@Nullable UUID evidenceId) {
	}

	/** What a photo is for. */
	public enum EvidencePurpose {
		/** Shows what an event is about. */
		EVENT,
		/** The candidate's face, taken at check-in. */
		SELFIE,
		/** The candidate's student ID, taken at check-in. */
		ID_CARD,
		/** The check-in on the phone (sent through the API, not uploaded by the Secure Client): the turned-head frames. */
		LIVENESS,
		/** The identity document photographed on the phone. */
		DOCUMENT,
		/** One side of the room, or the desk. */
		ROOM,
		/** The person at the computer, compared with the phone's selfie. */
		DESK_FACE;

		/** What the Secure Client may upload itself; the rest only comes through the check-in endpoints. */
		boolean uploadable() {
			return this == EVENT || this == SELFIE || this == ID_CARD;
		}
	}

	/** The Secure Client asks where to upload a photo: a JPEG of this many bytes. */
	public record EvidenceUploadRequest(
			@NotNull @Pattern(regexp = "image/jpeg") String contentType,
			@Min(1) @Max(MAX_EVIDENCE_BYTES) long size,
			/** EVENT when absent. */
			@Nullable EvidencePurpose purpose) {
	}

	/**
	 * Where to upload the photo: a single PUT to {@code uploadUrl} with these headers, before
	 * {@code expiresAt}. The event that the photo shows then carries its {@code evidenceId}.
	 */
	public record EvidenceUpload(UUID evidenceId, String uploadUrl, Map<String, String> headers, Instant expiresAt) {
	}

	/** The batch number the server now has. */
	public record BatchReceipt(long seq) {
	}

	/** An event as the proctor sees it. */
	/** An event as the proctor sees it; {@code evidenceUrl} shows its photo for a few minutes. */
	public record EventView(UUID id, ProctoringEventType type, Severity severity, EventSource source,
			Instant occurredAt, Instant receivedAt, @Nullable Long batchSeq, Map<String, Object> data,
			@Nullable UUID evidenceId, @Nullable String evidenceUrl, MonitorApi.ReviewStatus review, @Nullable String reviewNote) {
	}

	/** Upper bound of a batch body, in bytes. */
	static final int MAX_BATCH_BYTES = 64 * 1024;

	/** Upper bound of one evidence photo, in bytes. */
	static final int MAX_EVIDENCE_BYTES = 1024 * 1024;

	/** Photos one attempt may upload (about one every 30 s for a 3-hour exam, with margin). */
	static final int MAX_EVIDENCE_PER_ATTEMPT = 500;

}
