package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptService.MonitoredAttempt;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.proctoring.ProctoringApi.BatchReceipt;
import com.proctorlab.platform.proctoring.ProctoringApi.ClientEvent;
import com.proctorlab.platform.proctoring.ProctoringApi.EventBatch;
import com.proctorlab.platform.proctoring.ProctoringApi.EventView;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidenceUpload;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidenceUploadRequest;
import com.proctorlab.platform.proctoring.ProctoringApi.MonitoringSession;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.storage.ObjectStorage.PresignedUpload;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Monitoring of Secure Client exams. The client starts monitoring (and gets a signing key), then
 * sends signed, numbered batches of events; every batch is also a heartbeat. The server decides
 * each event's severity and records what it notices itself: restarts, lost batches, silences.
 */
@Service
// A 409 raised after an expired attempt was submitted automatically must not undo that submission.
@Transactional(noRollbackFor = ProblemException.class)
public class ProctoringService {

	/** How long an upload link works. */
	private static final Duration UPLOAD_LIFETIME = Duration.ofMinutes(5);

	/** The monitoring state of one attempt (a row of attempt_monitors). */
	record Monitor(String institutionId, int epoch, long lastSeq, Instant lastSeenAt, @Nullable Instant missedSince) {
	}

	private final AttemptService attempts;

	private final EventKeys keys;

	private final EventLog events;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Validator validator;

	private final Clock clock;

	private final ProctoringProperties properties;

	private final ObjectStorage storage;

	ProctoringService(AttemptService attempts, EventKeys keys, EventLog events, JdbcClient jdbc, JsonMapper json,
			Validator validator, Clock clock, ProctoringProperties properties, ObjectStorage storage) {
		this.attempts = attempts;
		this.keys = keys;
		this.events = events;
		this.jdbc = jdbc;
		this.json = json;
		this.validator = validator;
		this.clock = clock;
		this.properties = properties;
		this.storage = storage;
	}

	/**
	 * Starts (or restarts) monitoring: a new epoch, so a new key, and batch numbers from 1 again.
	 * Restarting during the exam is recorded.
	 */
	public MonitoringSession start(UUID attemptId) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		Instant now = clock.instant();
		Optional<Monitor> previous = monitor(attempt.id());
		int epoch = previous.map(Monitor::epoch).orElse(0) + 1;
		String institution = previous.map(Monitor::institutionId)
			.orElseGet(() -> CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new));
		jdbc.sql("""
				insert into attempt_monitors (attempt_id, institution_id, epoch, last_seq, last_seen_at, missed_since)
				values (:attempt, :institution, :epoch, 0, :now, null)
				on conflict (attempt_id) do update set epoch = :epoch, last_seq = 0, last_seen_at = :now, missed_since = null
				""")
			.param("attempt", attempt.id())
			.param("institution", institution)
			.param("epoch", epoch)
			.param("now", Timestamp.from(now))
			.update();
		previous.ifPresent(before -> {
			resumedIfSilent(attempt.id(), before, now);
			if (before.epoch() > 0) {
				events.record(attempt.id(), institution, ProctoringEventType.CLIENT_RESTARTED, EventSource.SERVER, now, now, null,
						Map.of("epoch", epoch));
			}
		});
		return new MonitoringSession(epoch, Base64.getEncoder().encodeToString(keys.key(attempt.id(), epoch)),
				seconds(properties.checkInterval()), seconds(properties.heartbeatInterval()));
	}

	/**
	 * Checks a batch (epoch, signature over the exact body, number) and stores its events. A batch
	 * sent again after a lost answer is accepted without storing anything twice.
	 */
	public BatchReceipt receive(UUID attemptId, byte[] body, @Nullable String signature) {
		if (body.length > ProctoringApi.MAX_BATCH_BYTES) {
			throw new ProblemException(HttpStatus.CONTENT_TOO_LARGE, "Batch too large",
					"A batch may be at most " + ProctoringApi.MAX_BATCH_BYTES / 1024 + " KiB.");
		}
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		Monitor monitor = monitor(attempt.id())
			.orElseThrow(() -> ProblemException.conflict("Monitoring not started", "Start monitoring before sending events."));
		EventBatch batch = parse(body);
		if (batch.epoch() != monitor.epoch()) {
			throw ProblemException.conflict("Monitoring restarted",
					"This exam is now monitored by another Secure Client window. Close this one.");
		}
		if (!keys.verify(keys.key(attempt.id(), monitor.epoch()), body, signature)) {
			throw ProblemException.forbidden("Invalid signature", "The batch signature does not match its content.");
		}
		Instant now = clock.instant();
		if (batch.seq() < monitor.lastSeq()) {
			throw ProblemException.conflict("Batch already received",
					"Batch " + batch.seq() + " is older than the last one received (" + monitor.lastSeq() + ").");
		}
		resumedIfSilent(attempt.id(), monitor, now);
		if (batch.seq() > monitor.lastSeq()) {
			if (batch.seq() > monitor.lastSeq() + 1) {
				events.record(attempt.id(), monitor.institutionId(), ProctoringEventType.SEQUENCE_GAP, EventSource.SERVER, now, now,
						batch.seq(), Map.of("missingFrom", monitor.lastSeq() + 1, "missingTo", batch.seq() - 1));
			}
			requireOwnEvidence(attempt.id(), batch);
			for (ClientEvent event : batch.events()) {
				events.record(attempt.id(), monitor.institutionId(), event.type(), EventSource.CLIENT, event.at(), now, batch.seq(),
						event.data() == null ? Map.of() : event.data(), event.evidenceId());
			}
		}
		// Every batch, a retry included, shows the client is alive.
		jdbc.sql("update attempt_monitors set last_seq = :seq, last_seen_at = :now, missed_since = null where attempt_id = :attempt")
			.param("seq", Math.max(batch.seq(), monitor.lastSeq()))
			.param("now", Timestamp.from(now))
			.param("attempt", attempt.id())
			.update();
		return new BatchReceipt(Math.max(batch.seq(), monitor.lastSeq()));
	}

	/**
	 * Where the Secure Client uploads a photo for an event: a presigned link to the object storage,
	 * valid for one JPEG of the announced size, for a few minutes.
	 */
	public EvidenceUpload evidenceUpload(UUID attemptId, EvidenceUploadRequest request) {
		MonitoredAttempt attempt = attempts.runningSecureClientAttempt(attemptId);
		if (request.purpose() != null && !request.purpose().uploadable()) {
			throw ProblemException.badRequest("Not uploadable", "Photos of the phone check-in are sent through the check-in itself.");
		}
		Monitor monitor = monitor(attempt.id())
			.orElseThrow(() -> ProblemException.conflict("Monitoring not started", "Start monitoring before sending photos."));
		Integer uploaded = jdbc.sql("select count(*) from evidence where attempt_id = :attempt")
			.param("attempt", attempt.id()).query(Integer.class).single();
		if (uploaded >= ProctoringApi.MAX_EVIDENCE_PER_ATTEMPT) {
			throw ProblemException.conflict("Too many photos", "This attempt already has " + uploaded + " photos.");
		}
		UUID evidenceId = UUID.randomUUID();
		String key = ObjectStorage.evidenceKey(monitor.institutionId(), attempt.id(), evidenceId);
		Instant now = clock.instant();
		jdbc.sql("""
				insert into evidence (id, institution_id, attempt_id, object_key, content_type, size_bytes, created_at, purpose)
				values (:id, :institution, :attempt, :key, :type, :size, :now, :purpose)
				""")
			.param("id", evidenceId)
			.param("institution", monitor.institutionId())
			.param("attempt", attempt.id())
			.param("key", key)
			.param("type", request.contentType())
			.param("size", request.size())
			.param("now", Timestamp.from(now))
			.param("purpose", (request.purpose() == null ? ProctoringApi.EvidencePurpose.EVENT : request.purpose()).name())
			.update();
		PresignedUpload upload = storage.presignUpload(key, request.contentType(), request.size(), UPLOAD_LIFETIME);
		return new EvidenceUpload(evidenceId, upload.url(), upload.headers(), upload.expiresAt());
	}

	/** An attempt's events, for the proctor and the teacher. */
	@Transactional(readOnly = true)
	public List<EventView> events(UUID attemptId) {
		if (!attempts.exists(attemptId)) {
			throw new NotFoundException("Attempt not found", "No attempt with id " + attemptId + ".");
		}
		return events.forAttempt(attemptId, CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new));
	}

	private void resumedIfSilent(UUID attemptId, Monitor monitor, Instant now) {
		if (monitor.missedSince() != null) {
			events.record(attemptId, monitor.institutionId(), ProctoringEventType.HEARTBEAT_RESUMED, EventSource.SERVER, now, now, null,
					Map.of("silentSeconds", Duration.between(monitor.lastSeenAt(), now).toSeconds()));
		}
	}

	/** A photo named in a batch must have been requested for this attempt. */
	private void requireOwnEvidence(UUID attemptId, EventBatch batch) {
		List<UUID> named = batch.events().stream().map(ClientEvent::evidenceId).filter(Objects::nonNull).distinct().toList();
		if (named.isEmpty()) {
			return;
		}
		List<UUID> known = jdbc.sql("select id from evidence where attempt_id = :attempt and id in (:ids)")
			.param("attempt", attemptId)
			.param("ids", named)
			.query(UUID.class)
			.list();
		if (known.size() != named.size()) {
			throw ProblemException.badRequest("Invalid batch", "A photo named in the batch was not uploaded for this attempt.");
		}
	}

	private Optional<Monitor> monitor(UUID attemptId) {
		return jdbc.sql("select institution_id, epoch, last_seq, last_seen_at, missed_since from attempt_monitors where attempt_id = :attempt")
			.param("attempt", attemptId)
			.query((rs, n) -> new Monitor(rs.getString("institution_id"), rs.getInt("epoch"), rs.getLong("last_seq"),
					rs.getTimestamp("last_seen_at").toInstant(),
					rs.getTimestamp("missed_since") == null ? null : rs.getTimestamp("missed_since").toInstant()))
			.optional();
	}

	/** Reads and validates the batch from the exact bytes that were signed. */
	private EventBatch parse(byte[] body) {
		EventBatch batch;
		try {
			batch = json.readValue(body, EventBatch.class);
		}
		catch (JacksonException e) {
			throw ProblemException.badRequest("Invalid batch", "The body is not a valid event batch.");
		}
		Set<ConstraintViolation<EventBatch>> violations = validator.validate(batch);
		if (!violations.isEmpty()) {
			throw ProblemException.badRequest("Invalid batch", violations.stream()
				.map(v -> v.getPropertyPath() + " " + v.getMessage()).sorted().collect(Collectors.joining("; ")));
		}
		List<String> serverOnly = batch.events().stream().map(ClientEvent::type).filter(type -> !type.reportedByClient())
			.map(Enum::name).distinct().toList();
		if (!serverOnly.isEmpty()) {
			throw ProblemException.badRequest("Invalid batch", "Only the server records " + String.join(", ", serverOnly) + ".");
		}
		return batch;
	}

	private static int seconds(Duration duration) {
		return (int) Math.max(1, duration.toSeconds());
	}

}
