package com.proctorlab.platform.proctoring;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.proctoring.CheckInApi.CheckInRequest;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInReview;
import com.proctorlab.platform.proctoring.CheckInApi.CheckInView;
import com.proctorlab.platform.proctoring.CheckInApi.RejectRequest;

@RestController
class CheckInController {

	private static final String STAFF = "hasAnyRole('teacher', 'proctor', 'admin') and !hasAuthority('CLIENT_secure')";

	private final CheckInService checkIns;

	CheckInController(CheckInService checkIns) {
		this.checkIns = checkIns;
	}

	/** Secure Client: the check-in's status (and the calibration, once submitted). */
	@GetMapping("/api/attempts/{id}/checkin")
	CheckInView mine(@PathVariable UUID id) {
		return checkIns.mine(id);
	}

	/** Secure Client: consent, selfie, ID photo and calibration. */
	@PutMapping("/api/attempts/{id}/checkin")
	CheckInView submit(@PathVariable UUID id, @Valid @RequestBody CheckInRequest request) {
		return checkIns.submit(id, request);
	}

	@GetMapping("/api/sessions/{id}/checkins")
	@PreAuthorize(STAFF)
	List<CheckInReview> forSession(@PathVariable UUID id) {
		return checkIns.forSession(id);
	}

	@PostMapping("/api/attempts/{id}/checkin/approve")
	@PreAuthorize(STAFF)
	void approve(@PathVariable UUID id) {
		checkIns.approve(id);
	}

	@PostMapping("/api/attempts/{id}/checkin/reject")
	@PreAuthorize(STAFF)
	void reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request) {
		checkIns.reject(id, request.reason());
	}

}
