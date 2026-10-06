package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;


/** JSON shapes of the exam API. */
public final class ExamApi {

	private ExamApi() {
	}

	public record ExamRequest(
			@NotBlank @Size(max = 200) String title,
			@Size(max = 5000) @Nullable String description,
			@Min(1) @Max(600) int durationMinutes,
			@NotNull SecurityLevel securityLevel,
			/** Secure Client exams: how the check-in ends; when absent, unchanged (a new exam: a proctor approves, the room is scanned). */
			@Nullable @Valid CheckInPolicy checkIn,
			/** The pass mark (a percentage) and the certificate; when absent, unchanged (a new exam: none). */
			@Nullable @Valid ResultPolicy result) {
	}

	public record ItemRequest(
			@NotNull @DecimalMin("0") @DecimalMax("1000") BigDecimal points,
			@NotNull @Valid ItemContent content) {
	}

	public record ExamSummary(UUID id, String title, int durationMinutes, SecurityLevel securityLevel,
			long itemCount, BigDecimal totalPoints, Instant updatedAt, long sessionCount) {
	}

	/** What removing an exam did: DELETED with its unused sessions, or ARCHIVED because candidates' results depend on it. */
	public enum RemovalOutcome {
		DELETED, ARCHIVED
	}

	public record Removal(RemovalOutcome outcome) {
	}

	/** A picture uploaded for the questions of an exam. */
	public record ImageView(UUID id, String contentType, long size) {
	}

	/** A picture's bytes, in Base64 (small, and readable by the Secure Client, which only exchanges text with the API). */
	public record ImageData(UUID id, String contentType, String data) {
	}

	public record ItemView(UUID id, int position, BigDecimal points, ItemContent content) {

		static ItemView of(ExamItem item) {
			return new ItemView(item.getId(), item.getPosition(), item.getPoints(), item.getContent());
		}

	}

	public record ExamDetails(UUID id, String title, @Nullable String description, int durationMinutes,
			SecurityLevel securityLevel, BigDecimal totalPoints, List<ItemView> items, Instant createdAt,
			Instant updatedAt, boolean archived, CheckInPolicy checkIn, ResultPolicy result) {

		static ExamDetails of(Exam exam) {
			return new ExamDetails(exam.getId(), exam.getTitle(), exam.getDescription(), exam.getDurationMinutes(),
					exam.getSecurityLevel(), exam.totalPoints(), exam.getItems().stream().map(ItemView::of).toList(),
					exam.getCreatedAt(), exam.getUpdatedAt(), exam.isArchived(), exam.getCheckIn(), exam.getResult());
		}

	}

}
