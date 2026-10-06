package com.proctorlab.platform.certificate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** JSON shapes of certificates and their templates. */
public final class CertificateApi {

	private CertificateApi() {
	}

	public enum FieldType {
		/** Text, with {{placeholders}}, wrapped in the field's width. */
		TEXT,
		/** A QR code of the certificate's verification link, {@code width} wide (and as high). */
		QR
	}

	public enum FontFamily {
		/** Lato. */
		SANS,
		/** Spectral. */
		SERIF,
		/** Great Vibes, a handwriting style for names. */
		SCRIPT
	}

	public enum Align {
		LEFT, CENTER, RIGHT
	}

	/**
	 * One thing drawn on the certificate. Positions and widths are fractions of the page (0 to 1, from the top left), so a
	 * template fits any page size; {@code fontSize} is in points on a page 842 points (A4) wide, and scales with the page.
	 * {@code letterSpacing} is in ems.
	 */
	public record CertificateField(
			@NotBlank @Size(max = 40) String id,
			@NotNull FieldType type,
			@Size(max = 600) @Nullable String text,
			@DecimalMin("0") @DecimalMax("1") double x,
			@DecimalMin("0") @DecimalMax("1") double y,
			@DecimalMin("0.02") @DecimalMax("1") double width,
			@DecimalMin("4") @DecimalMax("160") double fontSize,
			@NotNull FontFamily font,
			boolean bold,
			@NotNull @Pattern(regexp = "#[0-9a-fA-F]{6}") String color,
			@NotNull Align align,
			@DecimalMin("0") @DecimalMax("1") double letterSpacing) {
	}

	public record CertificateTemplateRequest(@NotNull @Size(max = 40) List<@NotNull @Valid CertificateField> fields) {
	}

	/** A {{placeholder}}: its key, what it is, and what the preview shows for it. */
	public record CertificatePlaceholder(String key, String label, String sample) {
	}

	/**
	 * An exam's certificate template. {@code background}: BUILT_IN (the ProctorLab design), or the type of the uploaded image or
	 * PDF. The page size is in points.
	 */
	public record CertificateTemplateView(String background, double pageWidth, double pageHeight, List<CertificateField> fields, List<CertificatePlaceholder> placeholders,
			boolean saved) {
	}

	/** A certificate, for its holder. {@code pdfUrl} and {@code verifyUrl} are public links. */
	public record CertificateView(String code, UUID attemptId, String examTitle, String candidateName, Instant issuedAt, BigDecimal percent,
			int passingScore, String pdfUrl, String verifyUrl) {
	}

	/** What anyone with the code sees on the verification page. */
	public record Verification(String code, String candidateName, String examTitle, String institution, @Nullable String teacherName,
			Instant issuedAt, BigDecimal percent, int passingScore, String pdfUrl) {
	}

	/** The certificates of a session, for its staff. */
	public record IssuedCertificate(UUID attemptId, String code, Instant issuedAt, BigDecimal percent, String pdfUrl) {
	}

}
