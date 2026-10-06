package com.proctorlab.platform.proctoring;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.proctoring.RiskEngine.RiskLevel;

/** JSON shapes of the live proctor dashboard. */
public final class MonitorApi {

	private MonitorApi() {
	}

	public enum SeatStatus {
		NOT_STARTED, CHECKING_IN, CHECK_IN_WAITING, IN_PROGRESS, SUBMITTED, TERMINATED
	}

	public enum ReviewStatus {
		PENDING, CONFIRMED, DISMISSED
	}

	/** One candidate: where they are, whether their Secure Client is connected, and how worrying it looks. */
	public record Seat(@Nullable UUID attemptId, String email, @Nullable String name, SeatStatus status,
			@Nullable Instant deadline, boolean online, int risk, RiskLevel level, @Nullable Alert lastFlag, int flags,
			@Nullable PhoneCheckIn phone) {
	}

	/**
	 * While a candidate checks in: whether their phone is connected and done, how many of its checks passed or went to a
	 * proctor, and how many must be taken again.
	 */
	public record PhoneCheckIn(boolean paired, boolean finished, int done, int toRetake) {
	}

	/** A flag, as the alert panel and the timeline show it; {@code evidenceUrl} works for a few minutes. */
	public record Alert(UUID eventId, UUID attemptId, String candidate, ProctoringEventType type, Severity severity,
			Instant occurredAt, Instant receivedAt, Map<String, Object> data, @Nullable String evidenceUrl, ReviewStatus review) {
	}

	/** The whole session, when the dashboard opens (then kept up to date by MonitorUpdate). */
	public record MonitorSnapshot(UUID sessionId, String title, String examTitle, Instant serverTime, List<Seat> seats, List<Alert> alerts) {
	}

	/** Pushed on /topic/sessions/{id}/monitor: a seat changed, with the flags that just came in. */
	public record MonitorUpdate(Seat seat, List<Alert> alerts) {
	}

	public record ReviewRequest(@NotNull ReviewStatus status, @Nullable @Size(max = 500) String note) {
	}

	public enum MessageKind {
		MESSAGE, WARNING, TERMINATED
	}

	public record MessageRequest(@NotNull MessageKind kind, @NotBlank @Size(max = 1000) String text) {
	}

	public record TerminateRequest(@NotBlank @Size(max = 1000) String reason) {
	}

	/** A message to a candidate, pushed on /user/queue/messages and kept for the Secure Client. */
	public record ProctorMessage(UUID id, UUID attemptId, MessageKind kind, String text, Instant sentAt) {
	}

}
