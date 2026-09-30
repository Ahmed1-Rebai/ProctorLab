package com.proctorlab.platform.client;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.attempt.AttemptApi.MySession;
import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptStatus;
import com.proctorlab.platform.client.ClientApi.ClientToken;
import com.proctorlab.platform.client.ClientApi.LaunchTicket;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.SecurityLevel;
import com.proctorlab.platform.identity.ClientTokens;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Hands a signed-in candidate over from the web app to the Secure Client without a second login:
 * the web app gets a single-use ticket (valid one minute) and opens {@code proctorlab://launch};
 * the Secure Client exchanges the ticket for its own token. Only a SHA-256 hash of each ticket is
 * stored.
 */
@Service
public class LaunchTickets {

	private static final SecureRandom RANDOM = new SecureRandom();

	/** A Secure Client token never outlives this, nor the session's end by more than the margin. */
	private static final Duration MAX_TOKEN_LIFETIME = Duration.ofHours(4);

	private static final Duration AFTER_SESSION_END = Duration.ofMinutes(15);

	private final JdbcClient jdbc;

	private final AttemptService attempts;

	private final ClientTokens tokens;

	private final JsonMapper json;

	private final Clock clock;

	private final Duration lifetime;

	private final String apiUrl;

	LaunchTickets(JdbcClient jdbc, AttemptService attempts, ClientTokens tokens, JsonMapper json, Clock clock,
			SecureClientProperties properties, @Value("${proctorlab.public-api-url}") String apiUrl) {
		this.jdbc = jdbc;
		this.attempts = attempts;
		this.tokens = tokens;
		this.json = json;
		this.clock = clock;
		this.lifetime = properties.ticketLifetime();
		this.apiUrl = apiUrl;
	}

	/** For a candidate signed in to the web app, invited to an open Secure Client session. */
	@Transactional
	public LaunchTicket issue(UUID sessionId) {
		MySession session = attempts.mySessions().stream().filter(s -> s.sessionId().equals(sessionId)).findFirst()
			.orElseThrow(() -> new com.proctorlab.platform.common.NotFoundException("Session not found", "You are not invited to this session."));
		if (session.securityLevel() != SecurityLevel.SECURE_CLIENT) {
			throw ProblemException.conflict("Browser exam", "This exam is taken in the web browser: start it from your list of exams.");
		}
		if (session.attemptStatus() == AttemptStatus.SUBMITTED || session.attemptStatus() == AttemptStatus.TERMINATED) {
			throw ProblemException.conflict("Already submitted", "You have already submitted this exam.");
		}
		switch (session.sessionStatus()) {
			case SCHEDULED -> throw ProblemException.conflict("Not open yet", "This session opens at " + session.startsAt() + ".");
			case CLOSED -> throw ProblemException.conflict("Session closed", "This session closed at " + session.endsAt() + ".");
			case OPEN -> {
			}
		}
		byte[] random = new byte[32];
		RANDOM.nextBytes(random);
		String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
		Instant now = clock.instant();
		Instant expiresAt = now.plus(lifetime);
		jdbc.sql("""
				insert into launch_tickets (id, institution_id, session_id, user_id, token_hash, claims, expires_at, created_at)
				values (:id, :institution, :session, :user, :hash, cast(:claims as jsonb), :expires, :now)
				""")
			.param("id", UUID.randomUUID())
			.param("institution", CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new))
			.param("session", sessionId)
			.param("user", CurrentUser.id())
			.param("hash", sha256(ticket))
			.param("claims", json.writeValueAsString(CurrentUser.identityClaims()))
			.param("expires", java.sql.Timestamp.from(expiresAt))
			.param("now", java.sql.Timestamp.from(now))
			.update();
		String launchUrl = "proctorlab://launch?ticket=" + ticket + "&api=" + URLEncoder.encode(apiUrl, StandardCharsets.UTF_8);
		return new LaunchTicket(ticket, launchUrl, expiresAt);
	}

	/** Called by the Secure Client (not signed in yet): turns a valid ticket into a client token, once. */
	@Transactional
	public ClientToken exchange(String ticket) {
		record Row(UUID id, String userId, UUID sessionId, String claims, Instant expiresAt, Instant usedAt, Instant sessionEnd) {
		}
		Row row = jdbc.sql("""
				select t.id, t.user_id, t.session_id, t.claims::text as claims, t.expires_at, t.used_at, s.ends_at
				from launch_tickets t join exam_sessions s on s.id = t.session_id
				where t.token_hash = :hash
				for update of t
				""")
			.param("hash", sha256(ticket))
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("user_id"),
					rs.getObject("session_id", UUID.class), rs.getString("claims"),
					rs.getTimestamp("expires_at").toInstant(),
					rs.getTimestamp("used_at") == null ? null : rs.getTimestamp("used_at").toInstant(),
					rs.getTimestamp("ends_at").toInstant()))
			.optional()
			.orElseThrow(() -> invalid("This launch link is not valid."));
		Instant now = clock.instant();
		if (row.usedAt() != null) {
			throw invalid("This launch link was already used.");
		}
		if (!now.isBefore(row.expiresAt())) {
			throw invalid("This launch link has expired.");
		}
		jdbc.sql("update launch_tickets set used_at = :now where id = :id")
			.param("now", java.sql.Timestamp.from(now)).param("id", row.id()).update();

		Map<String, Object> claims = new HashMap<>(json.readValue(row.claims(), new TypeReference<Map<String, Object>>() {
		}));
		claims.put(ClientTokens.SESSION_CLAIM, row.sessionId().toString());
		Instant byLifetime = now.plus(MAX_TOKEN_LIFETIME);
		Instant bySession = row.sessionEnd().plus(AFTER_SESSION_END);
		Instant expiresAt = byLifetime.isBefore(bySession) ? byLifetime : bySession;
		return new ClientToken(tokens.issue(row.userId(), claims, expiresAt).getTokenValue(), expiresAt);
	}

	private static ProblemException invalid(String reason) {
		return new ProblemException(HttpStatus.UNAUTHORIZED, "Invalid launch link",
				reason + " Open the exam again from the ProctorLab website.");
	}

	static String sha256(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

}
