package com.proctorlab.platform.client;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.proctorlab.platform.attempt.AttemptApi.MySession;
import com.proctorlab.platform.attempt.DeviceReport;

/** JSON shapes of the Secure Client API. */
public final class ClientApi {

	private ClientApi() {
	}

	/** A single-use ticket and the link that opens the Secure Client with it. */
	public record LaunchTicket(String ticket, String launchUrl, Instant expiresAt) {
	}

	public record TokenRequest(@NotBlank @Size(max = 100) String ticket) {
	}

	public record ClientToken(String token, Instant expiresAt) {
	}

	/** Everything the Secure Client needs before the candidate starts. */
	public record ClientSession(MySession session, String candidateName, String candidateEmail, List<String> blockedApps) {
	}

	public record ClientStartRequest(@NotBlank @Size(max = 20) String accessCode, @NotNull @Valid DeviceReport systemCheck) {
	}

}
