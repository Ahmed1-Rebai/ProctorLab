package com.proctorlab.platform.proctoring;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptService.MonitoredAttempt;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.identity.ClientTokens;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.proctoring.MobileCheckInApi.MobileToken;
import com.proctorlab.platform.proctoring.MobileCheckInApi.Pairing;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Hands a candidate's check-in to their phone. The Secure Client asks for a pairing: a secret for the QR code and an
 * 8-character code to type instead. The first phone that opens either gets a token for this attempt's check-in, and nothing
 * else; the pairing then cannot be used again. Only hashes are stored.
 */
@Service
@Transactional(noRollbackFor = ProblemException.class)
public class CheckInPairings {

	/** Crockford's base 32: no I, L, O or U, so that nothing is misread when typed. */
	static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

	static final Duration LIFETIME = Duration.ofMinutes(15);

	/** Long enough for the whole check-in on the phone. */
	static final Duration TOKEN_LIFETIME = Duration.ofMinutes(45);

	private static final SecureRandom RANDOM = new SecureRandom();

	private final AttemptService attempts;

	private final ClientTokens tokens;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	private final String webUrl;

	CheckInPairings(AttemptService attempts, ClientTokens tokens, JdbcClient jdbc, JsonMapper json, Clock clock, ApplicationEventPublisher publisher,
			@Value("${proctorlab.public-web-url}") String webUrl) {
		this.attempts = attempts;
		this.tokens = tokens;
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.publisher = publisher;
		this.webUrl = webUrl.replaceAll("/+$", "");
	}

	/** Secure Client: a new pairing for the attempt (an earlier one stops working). */
	public Pairing pair(UUID attemptId) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		if (attempts.mine(attempt.id()).status() != com.proctorlab.platform.attempt.AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Not checking in", "The exam has already started: there is nothing to check in.");
		}
		byte[] random = new byte[32];
		RANDOM.nextBytes(random);
		String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
		String code = newCode();
		Instant now = clock.instant();
		Instant expiresAt = now.plus(LIFETIME);
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		jdbc.sql("delete from checkin_pairings where attempt_id = :attempt and paired_at is null").param("attempt", attempt.id()).update();
		jdbc.sql("""
				insert into checkin_pairings (id, institution_id, attempt_id, user_id, claims, token_hash, code_hash, expires_at, created_at)
				values (:id, :institution, :attempt, :user, cast(:claims as jsonb), :token, :code, :expires, :now)
				""")
			.param("id", UUID.randomUUID())
			.param("institution", institution)
			.param("attempt", attempt.id())
			.param("user", CurrentUser.id())
			.param("claims", json.writeValueAsString(CurrentUser.identityClaims()))
			.param("token", sha256(secret))
			.param("code", sha256(normalize(code)))
			.param("expires", Timestamp.from(expiresAt))
			.param("now", Timestamp.from(now))
			.update();
		return new Pairing(code.substring(0, 4) + "-" + code.substring(4), webUrl + "/checkin/" + secret, expiresAt);
	}

	/** The phone: the QR link's secret or the typed code for a check-in token. No sign-in. */
	public MobileToken open(@Nullable String secret, @Nullable String code, @Nullable String userAgent) {
		String hash = secret != null && !secret.isBlank() ? sha256(secret.strip()) : sha256(normalize(code == null ? "" : code));
		String column = secret != null && !secret.isBlank() ? "token_hash" : "code_hash";
		record Row(UUID id, UUID attemptId, String userId, String institution, String claims, Instant expiresAt, @Nullable Instant pairedAt) {
		}
		Row row = jdbc.sql("""
				select id, attempt_id, user_id, institution_id, claims::text as claims, expires_at, paired_at
				from checkin_pairings where %s = :hash for update
				""".formatted(column))
			.param("hash", hash)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("attempt_id", UUID.class), rs.getString("user_id"),
					rs.getString("institution_id"), rs.getString("claims"), rs.getTimestamp("expires_at").toInstant(),
					rs.getTimestamp("paired_at") == null ? null : rs.getTimestamp("paired_at").toInstant()))
			.optional()
			.orElseThrow(() -> invalid("This code is not valid. Check it on your computer's screen."));
		Instant now = clock.instant();
		if (row.pairedAt() != null) {
			throw invalid("This code was already used on another phone. Ask your computer for a new one.");
		}
		if (!now.isBefore(row.expiresAt())) {
			throw invalid("This code has expired. Ask your computer for a new one.");
		}
		jdbc.sql("update checkin_pairings set paired_at = :now, user_agent = :agent where id = :id")
			.param("now", Timestamp.from(now))
			.param("agent", userAgent == null ? null : userAgent.substring(0, Math.min(300, userAgent.length())))
			.param("id", row.id())
			.update();
		Map<String, Object> claims = new HashMap<>(json.readValue(row.claims(), new TypeReference<Map<String, Object>>() {
		}));
		claims.put(ClientTokens.ATTEMPT_CLAIM, row.attemptId().toString());
		Instant expiresAt = now.plus(TOKEN_LIFETIME);
		publisher.publishEvent(new SeatChanged(row.attemptId(), row.institution()));
		return new MobileToken(tokens.issue(row.userId(), claims, expiresAt, ClientTokens.MOBILE).getTokenValue(), expiresAt);
	}

	/** Whether a phone has opened the attempt's check-in, and whether it said it was done. */
	record PhoneState(boolean paired, boolean finished) {
	}

	PhoneState phone(UUID attemptId) {
		return jdbc.sql("""
				select bool_or(paired_at is not null) as paired, bool_or(finished_at is not null) as finished
				from checkin_pairings where attempt_id = :attempt
				""")
			.param("attempt", attemptId)
			.query((rs, n) -> new PhoneState(rs.getBoolean("paired"), rs.getBoolean("finished")))
			.single();
	}

	void finished(UUID attemptId) {
		jdbc.sql("update checkin_pairings set finished_at = :now where attempt_id = :attempt and paired_at is not null")
			.param("now", Timestamp.from(clock.instant()))
			.param("attempt", attemptId)
			.update();
	}

	/** Upper case, without spaces or dashes, with the letters people type for digits turned into those digits. */
	static String normalize(String code) {
		return code.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "").replace('O', '0').replace('I', '1').replace('L', '1');
	}

	private static String newCode() {
		StringBuilder code = new StringBuilder();
		for (int i = 0; i < 8; i++) {
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

	static String sha256(String value) {
		try {
			return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
				.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		}
		catch (java.security.NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(HttpStatus.UNAUTHORIZED, "Check-in code not valid", detail);
	}

}
