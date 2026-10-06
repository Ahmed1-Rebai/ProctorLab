package com.proctorlab.platform.certificate;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.certificate.CertificateApi.Align;
import com.proctorlab.platform.certificate.CertificateApi.CertificateField;
import com.proctorlab.platform.certificate.CertificateApi.FieldType;
import com.proctorlab.platform.certificate.CertificateApi.FontFamily;
import com.proctorlab.platform.certificate.CertificateApi.CertificateTemplateView;
import com.proctorlab.platform.certificate.CertificateRenderer.Background;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.ExamService;
import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Each exam's certificate template: its background (none: the built-in design) and its fields. Teachers edit it; issuing reads
 * it for any institution (in the background, with no one signed in), so the queries name the institution.
 */
@Service
@Transactional
public class CertificateTemplates {

	/** An uploaded background at most this large. */
	static final int MAX_BACKGROUND_BYTES = 8 * 1024 * 1024;

	private static final Map<String, byte[]> SIGNATURES = Map.of(
			"image/png", new byte[] { (byte) 0x89, 'P', 'N', 'G' },
			"image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF },
			"application/pdf", new byte[] { '%', 'P', 'D', 'F' });

	/** Fields for an uploaded design, centred: the design decides the rest. */
	static final List<CertificateField> CENTERED = List.of(
			text("title", "CERTIFICATE OF ACHIEVEMENT", 0.1, 0.14, 0.8, 11, FontFamily.SANS, true, BuiltInDesign.BLUE, 0.28),
			text("exam", "{{examTitle}}", 0.1, 0.2, 0.8, 28, FontFamily.SERIF, true, BuiltInDesign.NAVY, 0),
			text("intro", "This certifies that", 0.1, 0.37, 0.8, 12, FontFamily.SANS, false, BuiltInDesign.GREY, 0),
			text("name", "{{candidateName}}", 0.1, 0.41, 0.8, 46, FontFamily.SCRIPT, false, BuiltInDesign.NAVY, 0),
			text("body", "passed this exam on {{examDate}} with a score of {{score}}, above the required {{passingScore}}.", 0.17, 0.58, 0.66,
					12.5, FontFamily.SANS, false, "#3B4458", 0),
			text("teacher", "{{teacherName}}", 0.1, 0.76, 0.34, 14, FontFamily.SERIF, true, BuiltInDesign.NAVY, 0),
			text("role", "Instructor, {{institution}}", 0.1, 0.8, 0.34, 10, FontFamily.SANS, false, BuiltInDesign.GREY, 0),
			new CertificateField("qr", FieldType.QR, null, 0.81, 0.7, 0.09, 10, FontFamily.SANS, false, BuiltInDesign.NAVY, Align.LEFT, 0),
			text("id", "Certificate ID {{certificateId}}. Verify it at {{verifyUrl}}", 0.2, 0.9, 0.6, 8, FontFamily.SANS, false,
					BuiltInDesign.GREY, 0));

	private static CertificateField text(String id, String text, double x, double y, double width, double size, FontFamily font, boolean bold,
			String color, double spacing) {
		return new CertificateField(id, FieldType.TEXT, text, x, y, width, size, font, bold, color, Align.CENTER, spacing);
	}

	private static final TypeReference<List<CertificateField>> FIELDS = new TypeReference<>() {
	};

	/** A stored template; {@code backgroundKey} null: the built-in design. */
	record Stored(@Nullable String backgroundKey, @Nullable String backgroundType, float pageWidth, float pageHeight, List<CertificateField> fields) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ObjectStorage storage;

	private final CertificateRenderer renderer;

	private final ExamService exams;

	private final Clock clock;

	CertificateTemplates(JdbcClient jdbc, JsonMapper json, ObjectStorage storage, CertificateRenderer renderer, ExamService exams, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.storage = storage;
		this.renderer = renderer;
		this.exams = exams;
		this.clock = clock;
	}

	/** The exam's template, or the built-in one (for any institution: the caller names it). */
	Stored load(UUID examId, String institution) {
		return jdbc.sql("""
				select background_key, background_type, page_width, page_height, fields::text as fields
				from certificate_templates where exam_id = :exam and institution_id = :institution
				""")
			.param("exam", examId).param("institution", institution)
			.query((rs, n) -> new Stored(rs.getString("background_key"), rs.getString("background_type"), rs.getFloat("page_width"),
					rs.getFloat("page_height"), json.readValue(rs.getString("fields"), FIELDS)))
			.optional()
			.orElse(new Stored(null, null, BuiltInDesign.WIDTH, BuiltInDesign.HEIGHT, BuiltInDesign.FIELDS));
	}

	/** The background's bytes, or null for the built-in design. */
	@Nullable
	Background background(Stored template) {
		if (template.backgroundKey() == null) {
			return null;
		}
		byte[] bytes = storage.read(template.backgroundKey(), MAX_BACKGROUND_BYTES)
			.orElseThrow(() -> ProblemException.conflict("Background missing", "The certificate's background could not be read. Upload it again."));
		return new Background(bytes, template.backgroundType());
	}

	// ── Teachers ──

	@Transactional(readOnly = true)
	public CertificateTemplateView view(UUID examId) {
		exams.get(examId);
		return view(examId, load(examId, institution()));
	}

	private CertificateTemplateView view(UUID examId, Stored template) {
		boolean saved = jdbc.sql("select exists (select 1 from certificate_templates where exam_id = :exam)").param("exam", examId)
			.query(Boolean.class).single();
		return new CertificateTemplateView(template.backgroundType() == null ? "BUILT_IN" : template.backgroundType(), template.pageWidth(),
				template.pageHeight(), template.fields(), Placeholders.ALL, saved);
	}

	public CertificateTemplateView save(UUID examId, List<CertificateField> fields) {
		exams.get(examId);
		Stored current = load(examId, institution());
		Stored next = new Stored(current.backgroundKey(), current.backgroundType(), current.pageWidth(), current.pageHeight(), fields);
		upsert(examId, next);
		return view(examId, next);
	}

	/** A PNG, JPEG or PDF (its first page) as the background; the fields are kept, or centred ones start an uploaded design. */
	public CertificateTemplateView upload(UUID examId, byte[] bytes) {
		exams.get(examId);
		String type = typeOf(bytes).orElseThrow(() -> ProblemException.badRequest("Not a PNG, JPEG or PDF", "Upload the certificate's design as a PNG, JPEG or PDF file."));
		if (bytes.length > MAX_BACKGROUND_BYTES) {
			throw ProblemException.badRequest("File too large", "The design can be at most 8 MB.");
		}
		PDRectangle size;
		try {
			size = CertificateRenderer.pageSize(new Background(bytes, type));
		}
		catch (IOException | RuntimeException e) {
			throw ProblemException.badRequest("Unreadable file", "This file could not be read as a " + type.substring(type.indexOf('/') + 1).toUpperCase()
					+ ". Export the design again and upload it.");
		}
		String institution = institution();
		Stored current = load(examId, institution);
		String key = "certificate-templates/" + institution + "/" + examId + "/" + UUID.randomUUID();
		storage.put(key, bytes, type);
		if (current.backgroundKey() != null) {
			storage.delete(current.backgroundKey());
		}
		List<CertificateField> fields = current.fields().equals(BuiltInDesign.FIELDS) ? CENTERED : current.fields();
		Stored next = new Stored(key, type, size.getWidth(), size.getHeight(), fields);
		upsert(examId, next);
		return view(examId, next);
	}

	/** Back to the built-in design, with its own layout. */
	public CertificateTemplateView useBuiltIn(UUID examId) {
		exams.get(examId);
		Stored current = load(examId, institution());
		if (current.backgroundKey() != null) {
			storage.delete(current.backgroundKey());
		}
		Stored next = new Stored(null, null, BuiltInDesign.WIDTH, BuiltInDesign.HEIGHT, BuiltInDesign.FIELDS);
		upsert(examId, next);
		return view(examId, next);
	}

	/** The background as an image for the editor: the uploaded image itself, or a PNG of the built-in design or the PDF page. */
	@Transactional(readOnly = true)
	public Image backgroundImage(UUID examId) {
		exams.get(examId);
		Stored template = load(examId, institution());
		Background background = background(template);
		if (background != null && background.type().startsWith("image/")) {
			return new Image(background.bytes(), background.type());
		}
		return new Image(renderer.backgroundPng(background, 1684), "image/png");
	}

	public record Image(byte[] bytes, String type) {
	}

	/** The certificate with sample values, as a PDF: what candidates will receive. */
	@Transactional(readOnly = true)
	public byte[] preview(UUID examId) {
		exams.get(examId);
		Stored template = load(examId, institution());
		Map<String, String> values = Placeholders.samples();
		return renderer.render(background(template), template.fields(), values, "https://" + values.get("verifyUrl"));
	}

	private void upsert(UUID examId, Stored template) {
		jdbc.sql("""
				insert into certificate_templates (exam_id, institution_id, background_key, background_type, page_width, page_height, fields, updated_at)
				values (:exam, :institution, :key, :type, :w, :h, cast(:fields as jsonb), :now)
				on conflict (exam_id) do update set background_key = :key, background_type = :type, page_width = :w, page_height = :h,
				  fields = cast(:fields as jsonb), updated_at = :now
				""")
			.param("exam", examId).param("institution", institution()).param("key", template.backgroundKey())
			.param("type", template.backgroundType()).param("w", template.pageWidth()).param("h", template.pageHeight())
			.param("fields", json.writeValueAsString(template.fields())).param("now", Timestamp.from(clock.instant()))
			.update();
	}

	private static String institution() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

	/** PNG, JPEG or PDF, from the file's first bytes (its name and declared type are not trusted). */
	static Optional<String> typeOf(byte[] bytes) {
		return SIGNATURES.entrySet().stream()
			.filter(e -> bytes.length >= e.getValue().length && Arrays.equals(Arrays.copyOf(bytes, e.getValue().length), e.getValue()))
			.map(Map.Entry::getKey).findFirst();
	}

}
