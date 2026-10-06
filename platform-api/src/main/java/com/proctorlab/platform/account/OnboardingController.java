package com.proctorlab.platform.account;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.account.AccountApi.JoinRequest;
import com.proctorlab.platform.account.AccountApi.Joined;
import com.proctorlab.platform.account.AccountApi.OnboardingState;
import com.proctorlab.platform.account.AccountApi.OrganizationRequest;

/** A new account's first step, before it belongs to an organization. */
@RestController
class OnboardingController {

	private final OnboardingService onboarding;

	OnboardingController(OnboardingService onboarding) {
		this.onboarding = onboarding;
	}

	@GetMapping("/api/onboarding")
	OnboardingState state() {
		return onboarding.state();
	}

	@PostMapping("/api/onboarding/organization")
	@ResponseStatus(HttpStatus.CREATED)
	Joined createOrganization(@Valid @RequestBody OrganizationRequest request) {
		return onboarding.createOrganization(request);
	}

	@PostMapping("/api/onboarding/candidate")
	Joined joinAsCandidate(@Valid @RequestBody JoinRequest request) {
		return onboarding.joinAsCandidate(request.organizationId());
	}

}
