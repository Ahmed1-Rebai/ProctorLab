package com.proctorlab.platform.certificate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.certificate.CertificateApi.CertificateView;
import com.proctorlab.platform.certificate.CertificateApi.IssuedCertificate;
import com.proctorlab.platform.certificate.CertificateApi.Verification;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.exam.ResultPolicy;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Issues certificates and reads them. A candidate gets one when their attempt is submitted, its score is final (a coding task
 * graded) and reaches the exam's passing score, and the exam gives certificates. What it says is fixed when it is issued: its
 * PDF is rendered once and stored. Issuing also runs in the background (after a grading), so its queries name the institution.
 */
@Service
@Transactional
public class Certificates {

	private static final Logger log = LoggerFactory.getLogger(Certificates.class);

	/** Crockford's base 32: no I, L, O or U to misread. */
	private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

	private static final SecureRandom RANDOM = new SecureRandom();

	static final int MAX_PDF_BYTES = 20 * 1024 * 1024;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ObjectStorage storage;

	private final CertificateTemplates templates;

	private final CertificateRenderer renderer;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final String webUrl;

	private final DateTimeFormatter day;

	Certificates(JdbcClient jdbc, JsonMapper json, ObjectStorage storage, CertificateTemplates templates, CertificateRenderer renderer,
			ApplicationEventPublisher events, Clock clock, @Value("${proctorlab.web-url}") String webUrl,
			@Value("${proctorlab.time-zone}") ZoneId zone) {
		this.jdbc = jdbc;
		this.json = json;
		this.storage = storage;
		this.templates = templates;
		this.renderer = renderer;
		this.events = events;
		this.clock = clock;
		this.webUrl = webUrl.replaceAll("/+$", "");
		this.day = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(zone);
	}

	/** What decides an attempt's certificate, and what it would say. */
	private record Candidate(UUID attemptId, String institution, String candidateId, String status, @Nullable BigDecimal score,
			BigDecimal maxScore, boolean gradingPending, @Nullable Instant submittedAt, UUID examId, String examTitle, String sessionTitle,
			int durationMinutes, @Nullable String result, @Nullable String name, @Nullable String email, @Nullable String teacher,
			String institutionName) {
	}

	private static final String CANDIDATE = """
			select a.id, a.institution_id, a.candidate_id, a.status, a.score, a.max_score, a.submitted_at,
			       (a.coding_points is null and s.exam_snapshot @> '{"items": [{"content": {"type": "CODING"}}]}') as grading_pending,
			       s.exam_id, s.exam_snapshot->>'title' as exam_title, s.title as session_title,
			       (s.exam_snapshot->>'durationMinutes')::int as duration,
			       e.proctoring_config->'result' as result,
			       u.display_name, u.email, t.display_name as teacher, i.name as institution_name
			from attempts a
			join exam_sessions s on s.id = a.session_id
			join exams e on e.id = s.exam_id
			join institutions i on i.id = a.institution_id
			left join users u on u.id = a.candidate_id
			left join users t on t.id = e.created_by
			""";

	private Candidate candidate(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Candidate(rs.getObject("id", UUID.class), rs.getString("institution_id"), rs.getString("candidate_id"),
				rs.getString("status"), rs.getBigDecimal("score"), rs.getBigDecimal("max_score"), rs.getBoolean("grading_pending"),
				rs.getTimestamp("submitted_at") == null ? null : rs.getTimestamp("submitted_at").toInstant(),
				rs.getObject("exam_id", UUID.class), rs.getString("exam_title"), rs.getString("session_title"), rs.getInt("duration"),
				rs.getString("result"), rs.getString("display_name"), rs.getString("email"), rs.getString("teacher"),
				rs.getString("institution_name"));
	}

	// ── Issuing ──

	/** Issues the attempt's certificate if it has earned one and has none yet. Never fails the caller: a problem is logged. */
	public void evaluate(UUID attemptId) {
		try {
			jdbc.sql(CANDIDATE + " where a.id = :attempt").param("attempt", attemptId).query(this::candidate).optional()
				.ifPresent(this::issueIfEarned);
		}
		catch (RuntimeException e) {
			log.warn("Could not issue the certificate of attempt {}", attemptId, e);
		}
	}

	/** Every submitted attempt of the exam: after its passing score or certificate changed. */
	public void evaluateExam(UUID examId, String institution) {
		List<UUID> attempts = jdbc.sql("""
				select a.id from attempts a join exam_sessions s on s.id = a.session_id
				where s.exam_id = :exam and a.institution_id = :institution and a.status = 'SUBMITTED'
				  and not exists (select 1 from certificates c where c.attempt_id = a.id)
				""")
			.param("exam", examId).param("institution", institution).query(UUID.class).list();
		attempts.forEach(this::evaluate);
	}

	private void issueIfEarned(Candidate c) {
		// No setting, or a JSON null (exams saved before the setting existed): no pass mark, no certificate.
		ResultPolicy read = c.result() == null ? null : json.readValue(c.result(), ResultPolicy.class);
		ResultPolicy policy = read == null ? ResultPolicy.NONE : read;
		if (!policy.certificate() || policy.passingScore() == null || !"SUBMITTED".equals(c.status()) || c.gradingPending()
				|| c.score() == null || c.maxScore().signum() <= 0) {
			return;
		}
		BigDecimal percent = c.score().multiply(BigDecimal.valueOf(100)).divide(c.maxScore(), 2, RoundingMode.HALF_UP);
		if (!policy.passes(percent.doubleValue())) {
			return;
		}
		boolean issued = jdbc.sql("select exists (select 1 from certificates where attempt_id = :attempt)").param("attempt", c.attemptId())
			.query(Boolean.class).single();
		if (issued) {
			return;
		}
		Instant now = clock.instant();
		String code = newCode();
		Map<String, String> values = values(c, code, percent, policy.passingScore(), now);
		CertificateTemplates.Stored template = templates.load(c.examId(), c.institution());
		byte[] pdf = renderer.render(templates.background(template), template.fields(), values, verifyUrl(code));
		String key = "certificates/" + c.institution() + "/" + code + ".pdf";
		storage.put(key, pdf, "application/pdf");
		int inserted = jdbc.sql("""
				insert into certificates (id, code, institution_id, attempt_id, exam_id, candidate_id, candidate_name, exam_title, score,
				                          max_score, percent, passing_score, issued_at, pdf_key, values_json)
				values (:id, :code, :institution, :attempt, :exam, :candidate, :name, :title, :score, :max, :percent, :passing, :now, :key,
				        cast(:values as jsonb))
				on conflict (attempt_id) do nothing
				""")
			.param("id", UUID.randomUUID()).param("code", code).param("institution", c.institution()).param("attempt", c.attemptId())
			.param("exam", c.examId()).param("candidate", c.candidateId()).param("name", values.get("candidateName"))
			.param("title", c.examTitle()).param("score", c.score()).param("max", c.maxScore()).param("percent", percent)
			.param("passing", policy.passingScore()).param("now", Timestamp.from(now)).param("key", key)
			.param("values", json.writeValueAsString(values))
			.update();
		if (inserted == 0) {
			// Another thread issued it first: this PDF is not needed.
			storage.delete(key);
			return;
		}
		log.info("Certificate {} issued for attempt {} ({} %)", code, c.attemptId(), percent);
		events.publishEvent(new CertificateIssued(code, c.attemptId(), c.institution(), c.email(), values.get("candidateName"),
				c.examTitle(), verifyUrl(code)));
	}

	private Map<String, String> values(Candidate c, String code, BigDecimal percent, int passingScore, Instant now) {
		String name = c.name() != null && !c.name().isBlank() ? c.name() : c.email() != null ? c.email() : c.candidateId();
		Map<String, String> values = new LinkedHashMap<>();
		values.put("candidateName", name);
		values.put("studentName", name);
		values.put("candidateEmail", c.email() == null ? "" : c.email());
		values.put("examTitle", c.examTitle());
		values.put("sessionTitle", c.sessionTitle());
		values.put("score", percent(percent));
		values.put("points", number(c.score()) + " / " + number(c.maxScore()));
		values.put("passingScore", passingScore + "%");
		values.put("examDate", day.format(c.submittedAt() == null ? now : c.submittedAt()));
		values.put("date", day.format(now));
		values.put("duration", c.durationMinutes() + " minutes");
		values.put("certificateId", code);
		values.put("verifyUrl", verifyUrl(code).replaceFirst("^https?://", ""));
		values.put("teacherName", c.teacher() == null ? "" : c.teacher());
		values.put("institution", c.institutionName());
		return values;
	}

	/** 86% or 86.5%: one decimal at most, none when whole. */
	static String percent(BigDecimal percent) {
		return number(percent.setScale(1, RoundingMode.HALF_UP)) + "%";
	}

	private static String number(BigDecimal value) {
		return value.stripTrailingZeros().toPlainString();
	}

	/** PL- and four groups of four characters: 80 random bits, read and typed without ambiguity. */
	static String newCode() {
		StringBuilder code = new StringBuilder("PL");
		for (int i = 0; i < 16; i++) {
			if (i % 4 == 0) {
				code.append('-');
			}
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

	String verifyUrl(String code) {
		return webUrl + "/verify/" + code;
	}

	String pdfUrl(String code) {
		return webUrl + "/api/certificates/" + code + "/pdf";
	}

	// ── Reading ──

	private record Row(String code, UUID attemptId, String examTitle, String candidateName, Instant issuedAt, BigDecimal percent,
			int passingScore, String institution, @Nullable String teacher, String pdfKey) {
	}

	private static final String ROW = """
			select c.code, c.attempt_id, c.exam_title, c.candidate_name, c.issued_at, c.percent, c.passing_score, c.pdf_key,
			       i.name as institution, c.values_json->>'teacherName' as teacher
			from certificates c join institutions i on i.id = c.institution_id
			""";

	private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Row(rs.getString("code"), rs.getObject("attempt_id", UUID.class), rs.getString("exam_title"), rs.getString("candidate_name"),
				rs.getTimestamp("issued_at").toInstant(), rs.getBigDecimal("percent"), rs.getInt("passing_score"), rs.getString("institution"),
				rs.getString("teacher"), rs.getString("pdf_key"));
	}

	private CertificateView view(Row r) {
		return new CertificateView(r.code(), r.attemptId(), r.examTitle(), r.candidateName(), r.issuedAt(), r.percent(), r.passingScore(),
				pdfUrl(r.code()), verifyUrl(r.code()));
	}

	/** The signed-in candidate's certificates, newest first (any still due are issued first). */
	public List<CertificateView> mine() {
		List<UUID> due = jdbc.sql("""
				select a.id from attempts a join exam_sessions s on s.id = a.session_id join exams e on e.id = s.exam_id
				where a.candidate_id = :me and a.status = 'SUBMITTED' and (e.proctoring_config->'result'->>'certificate')::boolean
				  and not exists (select 1 from certificates c where c.attempt_id = a.id)
				""")
			.param("me", CurrentUser.id()).query(UUID.class).list();
		due.forEach(this::evaluate);
		return jdbc.sql(ROW + " where c.candidate_id = :me order by c.issued_at desc").param("me", CurrentUser.id()).query(this::row).list()
			.stream().map(this::view).toList();
	}

	/** The certificate of one of the signed-in candidate's attempts, if it earned one. */
	public Optional<CertificateView> forMyAttempt(UUID attemptId) {
		Optional<String> owner = jdbc.sql("select candidate_id from attempts where id = :attempt").param("attempt", attemptId)
			.query(String.class).optional();
		if (owner.isEmpty() || !owner.get().equals(CurrentUser.id())) {
			throw new NotFoundException("Attempt not found", "No attempt " + attemptId + " of yours.");
		}
		evaluate(attemptId);
		return jdbc.sql(ROW + " where c.attempt_id = :attempt").param("attempt", attemptId).query(this::row).optional().map(this::view);
	}

	/** What anyone with the code may check: who, which exam, when, and the score. */
	@Transactional(readOnly = true)
	public Verification verify(String code) {
		Row r = byCode(code);
		return new Verification(r.code(), r.candidateName(), r.examTitle(), r.institution(), r.teacher(), r.issuedAt(), r.percent(),
				r.passingScore(), pdfUrl(r.code()));
	}

	@Transactional(readOnly = true)
	public byte[] pdf(String code) {
		Row r = byCode(code);
		return storage.read(r.pdfKey(), MAX_PDF_BYTES)
			.orElseThrow(() -> new NotFoundException("Certificate file missing", "The PDF of certificate " + r.code() + " could not be read."));
	}

	private Row byCode(String code) {
		String normalized = code.strip().toUpperCase(Locale.ROOT);
		return jdbc.sql(ROW + " where c.code = :code").param("code", normalized).query(this::row).optional()
			.orElseThrow(() -> new NotFoundException("No such certificate", "No certificate has the ID " + normalized + "."));
	}

	/** A session's certificates, for its staff. */
	@Transactional(readOnly = true)
	public List<IssuedCertificate> forSession(UUID sessionId) {
		String institution = CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
		return jdbc.sql("""
				select c.attempt_id, c.code, c.issued_at, c.percent from certificates c join attempts a on a.id = c.attempt_id
				where a.session_id = :session and c.institution_id = :institution order by c.issued_at
				""")
			.param("session", sessionId).param("institution", institution)
			.query((rs, n) -> new IssuedCertificate(rs.getObject("attempt_id", UUID.class), rs.getString("code"),
					rs.getTimestamp("issued_at").toInstant(), rs.getBigDecimal("percent"), pdfUrl(rs.getString("code"))))
			.list();
	}

}
