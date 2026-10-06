package com.proctorlab.platform.proctoring;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.proctorlab.platform.exam.CheckInPolicy;
import com.proctorlab.platform.verification.Verdicts.Issue;
import com.proctorlab.platform.verification.Verdicts.Status;

/** JSON shapes of the check-in done on the candidate's phone. */
public final class MobileCheckInApi {

	private MobileCheckInApi() {
	}

	/** What the Secure Client shows: the code to type on the phone, and the link of the QR code. */
	public record Pairing(String code, String url, Instant expiresAt) {
	}

	/** The phone opens the check-in with the QR link's secret, or with the code typed by the candidate. */
	public record PairRequest(@Nullable @Size(max = 100) String token, @Nullable @Size(max = 20) String code) {

		@JsonIgnore
		@AssertTrue(message = "give the token of the QR code or the code")
		public boolean isOneGiven() {
			return (token != null && !token.isBlank()) != (code != null && !code.isBlank());
		}

	}

	/** The phone's token: it opens /api/mobile-checkin/** for this attempt only, until it expires. */
	public record MobileToken(String token, Instant expiresAt) {
	}

	/** What is checked. The room is photographed side by side, the desk last. */
	public enum CheckKind {
		SELFIE, DOCUMENT, ROOM_NORTH, ROOM_EAST, ROOM_SOUTH, ROOM_WEST, ROOM_DESK, DESK_FACE
	}

	/** A side of the room, as the phone guides the candidate around (a quarter turn each time), then the desk. */
	public enum RoomSide {

		NORTH, EAST, SOUTH, WEST, DESK;

		CheckKind kind() {
			return CheckKind.valueOf("ROOM_" + name());
		}

	}

	public enum DocumentType {
		NATIONAL_ID, PASSPORT, STUDENT_CARD, DRIVING_LICENCE, OTHER
	}

	/**
	 * One check's verdict: PASSED, FAILED (fix the issues and take the photo again, {@code triesLeft} more times) or REVIEW
	 * (a proctor decides). {@code photoUrls} are for proctors only (links valid a few minutes).
	 */
	public record CheckView(CheckKind kind, Status status, @Nullable Double score, List<Issue> issues, int tries, int triesLeft,
			Instant checkedAt, Map<String, Object> details, List<String> photoUrls) {
	}

	/**
	 * Where the check-in stands: what the exam requires, what is done, and whether the computer can finish ({@code ready}: every
	 * required check done on the phone, none waiting to be taken again).
	 */
	public record Progress(boolean paired, boolean phoneFinished, CheckInPolicy policy, List<CheckKind> required, List<CheckView> checks,
			boolean ready) {
	}

	/** What the phone shows: who is checking in for which exam, and the progress. */
	public record MobileState(String candidateName, String examTitle, String sessionTitle, Progress progress) {
	}

}
