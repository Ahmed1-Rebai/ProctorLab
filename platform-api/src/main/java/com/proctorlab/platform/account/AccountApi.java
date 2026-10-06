package com.proctorlab.platform.account;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** JSON shapes of a new account's first steps. */
public final class AccountApi {

	private AccountApi() {
	}

	/**
	 * Where a signed-in account stands: whether it has an organization, and the organizations that invited its (verified)
	 * email to an exam, which it may join as a candidate.
	 */
	public record OnboardingState(boolean hasOrganization, @Nullable String email, boolean emailVerified, List<Invitation> invitations) {
	}

	public record Invitation(String organizationId, String organizationName, OrganizationType type, List<String> sessions) {
	}

	public record OrganizationRequest(
			@NotBlank @Size(min = 2, max = 120) String name,
			@NotNull OrganizationType type,
			@NotNull @Pattern(regexp = "[A-Z]{2}") String country,
			@Nullable @Email @Size(max = 254) String billingEmail) {
	}

	public record JoinRequest(@NotBlank @Size(max = 64) String organizationId) {
	}

	/** The organization the account now belongs to; the app refreshes its token to see it. */
	public record Joined(String organizationId, String name, OrganizationType type, List<String> roles) {
	}

}
