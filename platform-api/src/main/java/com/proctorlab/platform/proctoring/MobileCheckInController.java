package com.proctorlab.platform.proctoring;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.proctoring.MobileCheckInApi.CheckView;
import com.proctorlab.platform.proctoring.MobileCheckInApi.DocumentType;
import com.proctorlab.platform.proctoring.MobileCheckInApi.MobileState;
import com.proctorlab.platform.proctoring.MobileCheckInApi.MobileToken;
import com.proctorlab.platform.proctoring.MobileCheckInApi.Pairing;
import com.proctorlab.platform.proctoring.MobileCheckInApi.PairRequest;
import com.proctorlab.platform.proctoring.MobileCheckInApi.Progress;
import com.proctorlab.platform.proctoring.MobileCheckInApi.RoomSide;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * The check-in on the candidate's phone. The Secure Client pairs a phone and follows its progress; the phone, with the
 * token it got from the pairing, takes the selfie, the document and the room, and gets each verdict at once.
 */
@RestController
class MobileCheckInController {

	private final CheckInPairings pairings;

	private final CheckInChecks checks;

	private final AttemptService attempts;

	private final ExamSessionService sessions;

	MobileCheckInController(CheckInPairings pairings, CheckInChecks checks, AttemptService attempts, ExamSessionService sessions) {
		this.pairings = pairings;
		this.checks = checks;
		this.attempts = attempts;
		this.sessions = sessions;
	}

	// ── The Secure Client ──────────────────────────────────────────────

	/** A QR code's link and a code for the candidate's phone (an earlier one stops working). */
	@PostMapping("/api/attempts/{id}/checkin/mobile")
	Pairing pair(@PathVariable UUID id) {
		return pairings.pair(id);
	}

	/** What the phone has done so far, and whether the computer can finish the check-in. */
	@GetMapping("/api/attempts/{id}/checkin/progress")
	Progress progress(@PathVariable UUID id) {
		attempts.runningSecureClientAttempt(id);
		return checks.progress(id);
	}

	/** The webcam's photo of the person at the computer, compared with the phone's selfie. */
	@PostMapping(path = "/api/attempts/{id}/checkin/desk-face", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	CheckView deskFace(@PathVariable UUID id, @RequestPart("photo") MultipartFile photo) throws IOException {
		attempts.runningSecureClientAttempt(id);
		return checks.deskFace(id, institution(), photo.getBytes());
	}

	// ── The phone ──────────────────────────────────────────────────────

	/** Opens the check-in with the QR link's secret or the typed code. No sign-in. */
	@PostMapping("/api/mobile-checkin/sessions")
	MobileToken open(@Valid @RequestBody PairRequest request, @RequestHeader(name = "User-Agent", required = false) @Nullable String agent) {
		return pairings.open(request.token(), request.code(), agent);
	}

	@GetMapping("/api/mobile-checkin/state")
	MobileState state() {
		UUID attemptId = attempt();
		var session = sessions.details(attempts.mine(attemptId).sessionId());
		return new MobileState(CurrentUser.displayName(), session.examTitle(), session.title(), checks.progress(attemptId));
	}

	/** The selfie: one frame facing the camera, then one with the head turned each way. */
	@PostMapping(path = "/api/mobile-checkin/selfie", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	CheckView selfie(@RequestPart("frames") List<MultipartFile> frames) throws IOException {
		if (frames.size() != 3) {
			throw ProblemException.badRequest("Three photos", "Send the photo facing the camera and the two with your head turned.");
		}
		List<byte[]> bytes = new ArrayList<>();
		for (MultipartFile frame : frames) {
			bytes.add(frame.getBytes());
		}
		return checks.selfie(attempt(), institution(), bytes);
	}

	@PostMapping(path = "/api/mobile-checkin/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	CheckView document(@RequestParam("type") DocumentType type, @RequestPart("photo") MultipartFile photo) throws IOException {
		return checks.document(attempt(), institution(), type, photo.getBytes());
	}

	@PostMapping(path = "/api/mobile-checkin/room/{side}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	CheckView room(@PathVariable RoomSide side, @RequestPart("photo") MultipartFile photo, @RequestParam(required = false) @Nullable Double heading)
			throws IOException {
		return checks.room(attempt(), institution(), side, photo.getBytes(), heading);
	}

	/** The phone is done: the candidate puts it away and continues on the computer. */
	@PostMapping("/api/mobile-checkin/finish")
	MobileState finish() {
		UUID attemptId = attempt();
		Progress progress = checks.progress(attemptId);
		if (!progress.ready()) {
			throw ProblemException.conflict("Not finished", "Some photos are still missing or must be taken again.");
		}
		pairings.finished(attemptId);
		return state();
	}

	private static UUID attempt() {
		return CurrentUser.mobileAttemptId().orElseThrow(() -> ProblemException.forbidden("Phone only", "This is for the check-in on your phone."));
	}

	private static String institution() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

}
