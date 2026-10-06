package com.proctorlab.platform.proctoring;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptStatus;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.CheckInPolicy;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.proctoring.MobileCheckInApi.CheckKind;
import com.proctorlab.platform.proctoring.MobileCheckInApi.CheckView;
import com.proctorlab.platform.proctoring.MobileCheckInApi.DocumentType;
import com.proctorlab.platform.proctoring.MobileCheckInApi.Progress;
import com.proctorlab.platform.proctoring.MobileCheckInApi.RoomSide;
import com.proctorlab.platform.proctoring.ProctoringApi.EvidencePurpose;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.verification.CheckInVision;
import com.proctorlab.platform.verification.Verdicts.Issue;
import com.proctorlab.platform.verification.Verdicts.Status;
import com.proctorlab.platform.verification.Verdicts.Verdict;

/**
 * The checks of a check-in: each photo is stored as evidence, analysed by the verification module, and its verdict kept.
 * A check that fails can be taken again; after {@link #MAX_TRIES} it is kept for a proctor (REVIEW), so that a candidate
 * is never stuck by a machine. Later photos are compared with the selfie's face.
 */
@Service
@Transactional(noRollbackFor = ProblemException.class)
public class CheckInChecks {

	static final int MAX_TRIES = 3;

	static final int MAX_PHOTO_BYTES = 8 * 1024 * 1024;

	private static final Duration VIEW_LIFETIME = Duration.ofMinutes(10);

	private final CheckInVision vision;

	private final ObjectStorage storage;

	private final AttemptService attempts;

	private final ExamSessionService sessions;

	private final CheckInPairings pairings;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	CheckInChecks(CheckInVision vision, ObjectStorage storage, AttemptService attempts, ExamSessionService sessions, CheckInPairings pairings,
			JdbcClient jdbc, JsonMapper json, Clock clock, ApplicationEventPublisher publisher) {
		this.vision = vision;
		this.storage = storage;
		this.attempts = attempts;
		this.sessions = sessions;
		this.pairings = pairings;
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
		this.publisher = publisher;
	}

	/** The checks an exam's check-in needs before the computer can finish it. */
	static List<CheckKind> required(CheckInPolicy policy) {
		List<CheckKind> kinds = new ArrayList<>(List.of(CheckKind.SELFIE, CheckKind.DOCUMENT));
		if (policy.roomScan()) {
			kinds.addAll(List.of(CheckKind.ROOM_NORTH, CheckKind.ROOM_EAST, CheckKind.ROOM_SOUTH, CheckKind.ROOM_WEST, CheckKind.ROOM_DESK));
		}
		return kinds;
	}

	/** The live selfie: facing the camera, then the head turned one way and the other. */
	public CheckView selfie(UUID attemptId, String institution, List<byte[]> frames) {
		requireCheckingIn(attemptId);
		List<UUID> evidence = new ArrayList<>();
		for (int i = 0; i < frames.size(); i++) {
			evidence.add(store(attemptId, institution, frames.get(i), i == 0 ? EvidencePurpose.SELFIE : EvidencePurpose.LIVENESS));
		}
		CheckInVision.SelfieAnalysis analysis = vision.selfie(frames);
		return save(attemptId, institution, CheckKind.SELFIE, analysis.verdict(), evidence, Map.of(), analysis.embedding());
	}

	/** The identity document, compared with the selfie. */
	public CheckView document(UUID attemptId, String institution, DocumentType type, byte[] photo) {
		requireCheckingIn(attemptId);
		float[] selfie = selfieEmbedding(attemptId).orElseThrow(() -> ProblemException.conflict("Selfie first",
				"Take the selfie first: your document is compared with it."));
		UUID evidence = store(attemptId, institution, photo, EvidencePurpose.DOCUMENT);
		Verdict verdict = vision.document(photo, selfie);
		return save(attemptId, institution, CheckKind.DOCUMENT, verdict, List.of(evidence), Map.of("documentType", type.name()), null);
	}

	/** One side of the room ({@code heading}: the phone's compass, in degrees, when it has one). */
	public CheckView room(UUID attemptId, String institution, RoomSide side, byte[] photo, @Nullable Double heading) {
		AttemptService.AttemptInfo attempt = requireCheckingIn(attemptId);
		if (!sessions.checkInPolicy(attempt.sessionId()).roomScan()) {
			throw ProblemException.conflict("No room scan", "This exam does not ask for photos of the room.");
		}
		Map<String, Long> others = new LinkedHashMap<>();
		for (CheckRow row : rows(attemptId)) {
			if (row.kind().name().startsWith("ROOM_") && row.kind() != side.kind() && row.details().get("fingerprint") instanceof Number n) {
				others.put(row.kind().name().substring("ROOM_".length()), n.longValue());
			}
		}
		UUID evidence = store(attemptId, institution, photo, EvidencePurpose.ROOM);
		// The desk, and the wall in front of it, show the exam computer: one screen is allowed there.
		CheckInVision.RoomAnalysis analysis = vision.room(photo, side == RoomSide.DESK || side == RoomSide.NORTH, others);
		Map<String, Object> details = new LinkedHashMap<>();
		details.put("fingerprint", analysis.fingerprint());
		if (heading != null) {
			details.put("heading", Math.round(heading));
		}
		return save(attemptId, institution, side.kind(), analysis.verdict(), List.of(evidence), details, null);
	}

	/** The webcam's view of the person at the computer, compared with the selfie taken on the phone. */
	public CheckView deskFace(UUID attemptId, String institution, byte[] photo) {
		requireCheckingIn(attemptId);
		float[] selfie = selfieEmbedding(attemptId).orElseThrow(() -> ProblemException.conflict("Phone first",
				"Take the selfie on your phone first: the person at the computer is compared with it."));
		UUID evidence = store(attemptId, institution, photo, EvidencePurpose.DESK_FACE);
		return save(attemptId, institution, CheckKind.DESK_FACE, vision.face(photo, selfie), List.of(evidence), Map.of(), null);
	}

	/**
	 * Without a phone: the webcam's selfie and ID photo, analysed the same way. A single selfie frame cannot show that the
	 * person is alive, so a proctor always decides.
	 */
	void fromComputer(UUID attemptId, String institution, UUID selfieEvidence, UUID idEvidence) {
		byte[] selfie = read(selfieEvidence);
		byte[] document = read(idEvidence);
		CheckInVision.SelfieAnalysis analysis = vision.selfie(List.of(selfie));
		List<Issue> issues = new ArrayList<>(analysis.verdict().issues());
		issues.add(new Issue("NO_LIVENESS", Status.REVIEW, "Taken without a phone: a proctor compares the photos.", List.of()));
		Status status = analysis.verdict().status() == Status.FAILED ? Status.FAILED : Status.REVIEW;
		save(attemptId, institution, CheckKind.SELFIE, new Verdict(status, issues, null), List.of(selfieEvidence), Map.of("source", "COMPUTER"),
				analysis.embedding());
		if (analysis.embedding() != null) {
			save(attemptId, institution, CheckKind.DOCUMENT, vision.document(document, analysis.embedding()), List.of(idEvidence),
					Map.of("source", "COMPUTER"), null);
		}
	}

	/** After a rejection: the candidate pairs a phone and takes every photo again (the earlier photos stay as evidence). */
	void restart(UUID attemptId) {
		jdbc.sql("delete from checkin_checks where attempt_id = :attempt").param("attempt", attemptId).update();
		jdbc.sql("delete from checkin_pairings where attempt_id = :attempt").param("attempt", attemptId).update();
	}

	public Progress progress(UUID attemptId) {
		AttemptService.AttemptInfo attempt = attempts.mine(attemptId);
		return progress(attempt.id(), sessions.checkInPolicy(attempt.sessionId()), false);
	}

	/** {@code withPhotos}: for proctors, links to every photo. */
	Progress progress(UUID attemptId, CheckInPolicy policy, boolean withPhotos) {
		List<CheckKind> required = required(policy);
		List<CheckView> checks = rows(attemptId).stream().map(row -> view(row, withPhotos)).toList();
		EnumSet<CheckKind> done = EnumSet.noneOf(CheckKind.class);
		checks.stream().filter(c -> c.status() != Status.FAILED).forEach(c -> done.add(c.kind()));
		CheckInPairings.PhoneState phone = pairings.phone(attemptId);
		return new Progress(phone.paired(), phone.finished(), policy, required, checks, done.containsAll(required));
	}

	/** The selfie's face description, when the selfie found one. */
	Optional<float[]> selfieEmbedding(UUID attemptId) {
		return jdbc.sql("select embedding from checkin_checks where attempt_id = :attempt and kind = 'SELFIE' and embedding is not null")
			.param("attempt", attemptId)
			.query((rs, n) -> {
				Array array = rs.getArray("embedding");
				Object[] values = (Object[]) array.getArray();
				float[] embedding = new float[values.length];
				for (int i = 0; i < values.length; i++) {
					embedding[i] = ((Number) values[i]).floatValue();
				}
				return embedding;
			})
			.optional();
	}

	/** The first photo of a check (the selfie's front frame, the document), for the check-in record. */
	Optional<UUID> firstPhoto(UUID attemptId, CheckKind kind) {
		return rows(attemptId).stream().filter(r -> r.kind() == kind && !r.evidence().isEmpty()).map(r -> r.evidence().getFirst()).findFirst();
	}

	private AttemptService.AttemptInfo requireCheckingIn(UUID attemptId) {
		AttemptService.AttemptInfo attempt = attempts.mine(attemptId);
		if (attempt.status() != AttemptStatus.CHECKING_IN) {
			throw ProblemException.conflict("Check-in over", "The check-in is over: continue on your computer.");
		}
		Boolean approved = jdbc.sql("select exists (select 1 from checkins where attempt_id = :attempt and status = 'APPROVED')")
			.param("attempt", attemptId).query(Boolean.class).single();
		if (approved) {
			throw ProblemException.conflict("Check-in over", "Your check-in was approved: continue on your computer.");
		}
		return attempt;
	}

	private UUID store(UUID attemptId, String institution, byte[] photo, EvidencePurpose purpose) {
		if (photo.length == 0 || photo.length > MAX_PHOTO_BYTES) {
			throw ProblemException.badRequest("Photo too large", "A photo can be at most 8 MB.");
		}
		UUID id = UUID.randomUUID();
		String key = ObjectStorage.evidenceKey(institution, attemptId, id);
		storage.put(key, photo, "image/jpeg");
		jdbc.sql("""
				insert into evidence (id, institution_id, attempt_id, object_key, content_type, size_bytes, created_at, purpose)
				values (:id, :institution, :attempt, :key, 'image/jpeg', :size, :now, :purpose)
				""")
			.param("id", id).param("institution", institution).param("attempt", attemptId).param("key", key)
			.param("size", photo.length).param("now", Timestamp.from(clock.instant())).param("purpose", purpose.name())
			.update();
		return id;
	}

	private byte[] read(UUID evidenceId) {
		String key = jdbc.sql("select object_key from evidence where id = :id").param("id", evidenceId).query(String.class).single();
		return storage.read(key, MAX_PHOTO_BYTES).orElseThrow(() -> ProblemException.badRequest("Photo missing", "The photo was not uploaded."));
	}

	private CheckView save(UUID attemptId, String institution, CheckKind kind, Verdict verdict, List<UUID> evidence, Map<String, Object> details,
			float @Nullable [] embedding) {
		int tries = jdbc.sql("select coalesce(max(tries), 0) from checkin_checks where attempt_id = :attempt and kind = :kind")
			.param("attempt", attemptId).param("kind", kind.name()).query(Integer.class).single() + 1;
		Status status = verdict.status();
		List<Issue> issues = new ArrayList<>(verdict.issues());
		// Out of tries: the photos go to a proctor instead of blocking the candidate.
		if (status == Status.FAILED && tries >= MAX_TRIES) {
			status = Status.REVIEW;
			issues.add(new Issue("TRIES_USED", Status.REVIEW, "A proctor will look at these photos.", List.of()));
		}
		Float[] boxed = null;
		if (embedding != null) {
			boxed = new Float[embedding.length];
			for (int i = 0; i < embedding.length; i++) {
				boxed[i] = embedding[i];
			}
		}
		Float[] stored = boxed;
		jdbc.sql("""
				insert into checkin_checks (attempt_id, kind, institution_id, status, score, issues, details, evidence_ids, embedding, tries, checked_at)
				values (:attempt, :kind, :institution, :status, :score, cast(:issues as jsonb), cast(:details as jsonb), :evidence, :embedding, :tries, :now)
				on conflict (attempt_id, kind) do update set status = :status, score = :score, issues = cast(:issues as jsonb),
				  details = cast(:details as jsonb), evidence_ids = :evidence, embedding = :embedding, tries = :tries, checked_at = :now
				""")
			.param("attempt", attemptId).param("kind", kind.name()).param("institution", institution).param("status", status.name())
			.param("score", verdict.score()).param("issues", json.writeValueAsString(issues)).param("details", json.writeValueAsString(details))
			.param("evidence", evidence.toArray(UUID[]::new)).param("embedding", stored).param("tries", tries)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		publisher.publishEvent(new SeatChanged(attemptId, institution));
		return rows(attemptId).stream().filter(r -> r.kind() == kind).findFirst().map(r -> view(r, false)).orElseThrow();
	}

	record CheckRow(CheckKind kind, Status status, @Nullable Double score, List<Issue> issues, Map<String, Object> details, List<UUID> evidence,
			int tries, java.time.Instant checkedAt) {
	}

	List<CheckRow> rows(UUID attemptId) {
		return jdbc.sql("""
				select kind, status, score, issues::text as issues, details::text as details, evidence_ids, tries, checked_at
				from checkin_checks where attempt_id = :attempt order by checked_at
				""")
			.param("attempt", attemptId)
			.query((rs, n) -> {
				Object[] ids = (Object[]) rs.getArray("evidence_ids").getArray();
				List<UUID> evidence = new ArrayList<>();
				for (Object id : ids) {
					evidence.add((UUID) id);
				}
				double score = rs.getDouble("score");
				return new CheckRow(CheckKind.valueOf(rs.getString("kind")), Status.valueOf(rs.getString("status")), rs.wasNull() ? null : score,
						json.readValue(rs.getString("issues"), new TypeReference<List<Issue>>() {
						}), json.readValue(rs.getString("details"), new TypeReference<Map<String, Object>>() {
						}), evidence, rs.getInt("tries"), rs.getTimestamp("checked_at").toInstant());
			})
			.list();
	}

	private CheckView view(CheckRow row, boolean withPhotos) {
		List<String> urls = List.of();
		if (withPhotos && !row.evidence().isEmpty()) {
			urls = jdbc.sql("select id, object_key from evidence where id in (:ids)").param("ids", row.evidence())
				.query((rs, n) -> Map.entry(rs.getObject("id", UUID.class), rs.getString("object_key"))).list().stream()
				.sorted(java.util.Comparator.comparingInt(e -> row.evidence().indexOf(e.getKey())))
				.map(e -> storage.presignDownload(e.getValue(), VIEW_LIFETIME)).toList();
		}
		Map<String, Object> details = new LinkedHashMap<>(row.details());
		details.remove("fingerprint");
		int triesLeft = row.status() == Status.FAILED ? Math.max(0, MAX_TRIES - row.tries()) : 0;
		return new CheckView(row.kind(), row.status(), row.score(), row.issues(), row.tries(), triesLeft, row.checkedAt(), details, urls);
	}

}
