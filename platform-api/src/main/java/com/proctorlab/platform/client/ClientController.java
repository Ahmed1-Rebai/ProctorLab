package com.proctorlab.platform.client;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.proctorlab.platform.attempt.AttemptApi.AttemptView;
import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.client.ClientApi.ClientSession;
import com.proctorlab.platform.client.ClientApi.ClientToken;
import com.proctorlab.platform.client.ClientApi.LaunchTicket;
import com.proctorlab.platform.client.ClientApi.ClientStartRequest;
import com.proctorlab.platform.client.ClientApi.TokenRequest;
import com.proctorlab.platform.identity.CurrentUser;

/** Launching the Secure Client from the web app, and the Secure Client's own endpoints. */
@RestController
class ClientController {

	private final LaunchTickets tickets;

	private final AttemptService attempts;

	private final List<String> blockedApps;

	ClientController(LaunchTickets tickets, AttemptService attempts, SecureClientProperties properties) {
		this.tickets = tickets;
		this.attempts = attempts;
		this.blockedApps = properties.blockedApps();
	}

	/** Web app: a single-use link that opens the Secure Client for this session. */
	@PostMapping("/api/sessions/{id}/launch-ticket")
	LaunchTicket launchTicket(@PathVariable UUID id) {
		return tickets.issue(id);
	}

	/** Secure Client: exchanges the ticket from the launch link for a client token. No sign-in needed. */
	@PostMapping("/api/client/tokens")
	ClientToken token(@Valid @RequestBody TokenRequest request) {
		return tickets.exchange(request.ticket());
	}

	/** Secure Client: the session, the candidate and the programs to close before starting. */
	@GetMapping("/api/client/session")
	ClientSession session() {
		return new ClientSession(attempts.secureClientSession(), CurrentUser.displayName(), CurrentUser.email(), blockedApps);
	}

	/** Secure Client: starts (201) or resumes (200) the attempt once the system check has passed. */
	@PostMapping("/api/client/attempts")
	ResponseEntity<AttemptView> start(@Valid @RequestBody ClientStartRequest request) {
		AttemptService.Started started = attempts.startFromSecureClient(request.accessCode(), request.systemCheck());
		if (!started.created()) {
			return ResponseEntity.ok(started.attempt());
		}
		return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentContextPath()
				.path("/api/attempts/{id}").buildAndExpand(started.attempt().id()).toUri())
			.body(started.attempt());
	}

}
