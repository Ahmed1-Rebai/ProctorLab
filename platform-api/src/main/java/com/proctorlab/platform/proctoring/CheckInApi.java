package com.proctorlab.platform.proctoring;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** JSON shapes of the check-in: consent, selfie, ID photo and gaze calibration, then a proctor's decision. */
public final class CheckInApi {

	private CheckInApi() {
	}

	public enum CheckInStatus {
		PENDING, APPROVED, REJECTED
	}

	/** The calibration targets: the centre of the screen and its four corners. */
	public enum Target {
		CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
	}

	/** Head and eye direction while the candidate looked at one target (averaged over about a second). */
	public record CalibrationPoint(@NotNull Target target, double yaw, double pitch, double eyeX, double eyeY) {
	}

	/** Where this candidate looks when looking at the screen; gaze is measured against it. */
	public record Calibration(@NotNull @Size(min = 5, max = 5) List<@Valid @NotNull CalibrationPoint> points) {

		@JsonIgnore
		@AssertTrue(message = "must have one point for each target")
		public boolean isOnePointPerTarget() {
			return points == null || points.stream().map(CalibrationPoint::target).distinct().count() == Target.values().length;
		}

	}

	/**
	 * The check-in's end, from the Secure Client. With a phone, the photos were taken and checked there: leave out the two
	 * evidence ids. Without a phone, the webcam's selfie and ID photo (uploaded first) are given, and a proctor decides.
	 */
	public record CheckInRequest(
			@NotBlank @Size(max = 20) String consentVersion,
			@Nullable UUID selfieEvidenceId,
			@Nullable UUID idCardEvidenceId,
			@NotNull @Valid Calibration calibration) {

		@JsonIgnore
		@AssertTrue(message = "give both photos (without a phone) or neither (the phone took them)")
		public boolean isBothOrNeither() {
			return (selfieEvidenceId == null) == (idCardEvidenceId == null);
		}

	}

	/** Who decided: a proctor, or the system because every check passed and the exam allows it. */
	public enum DecidedBy {
		PROCTOR, AUTOMATIC
	}

	/** The candidate's own check-in. */
	public record CheckInView(CheckInStatus status, Instant submittedAt, @Nullable String rejectReason, Calibration calibration,
			DecidedBy decidedBy) {
	}

	/** A check-in as the proctor reviews it; the photo links work for a few minutes. */
	public record CheckInReview(UUID attemptId, String candidateId, @Nullable String name, @Nullable String email,
			CheckInStatus status, Instant submittedAt, @Nullable String selfieUrl, @Nullable String idCardUrl, @Nullable Instant reviewedAt,
			@Nullable String rejectReason, DecidedBy decidedBy, MobileCheckInApi.Progress progress) {
	}

	public record RejectRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
