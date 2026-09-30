package com.proctorlab.platform.proctoring;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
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
			@Nullable @Size(max = 20) Map<String, Object> data) {
	}

	/** The batch number the server now has. */
	public record BatchReceipt(long seq) {
	}

	/** An event as the proctor sees it. */
	public record EventView(UUID id, ProctoringEventType type, Severity severity, EventSource source,
			Instant occurredAt, Instant receivedAt, @Nullable Long batchSeq, Map<String, Object> data) {
	}

	/** Upper bound of a batch body, in bytes. */
	static final int MAX_BATCH_BYTES = 64 * 1024;

}
