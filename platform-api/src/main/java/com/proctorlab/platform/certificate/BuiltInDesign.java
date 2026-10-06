package com.proctorlab.platform.certificate;

import java.util.List;

import com.proctorlab.platform.certificate.CertificateApi.Align;
import com.proctorlab.platform.certificate.CertificateApi.CertificateField;
import com.proctorlab.platform.certificate.CertificateApi.FieldType;
import com.proctorlab.platform.certificate.CertificateApi.FontFamily;

/**
 * The certificate used when the teacher uploads no design: A4 landscape, a navy band with the ProctorLab mark and a seal on
 * the left (drawn by {@link CertificateRenderer}), and these fields on the right, which the teacher may move and edit.
 */
final class BuiltInDesign {

	private BuiltInDesign() {
	}

	static final float WIDTH = 842;

	static final float HEIGHT = 595;

	/** The band's width, as a fraction of the page. */
	static final float BAND = 0.255f;

	static final String NAVY = "#11234A";

	static final String BLUE = "#0A5EF8";

	static final String GREY = "#5B6478";

	static final List<CertificateField> FIELDS = List.of(
			text("title", "CERTIFICATE OF ACHIEVEMENT", 0.32, 0.13, 0.62, 10.5, FontFamily.SANS, true, BLUE, 0.28),
			text("exam", "{{examTitle}}", 0.32, 0.18, 0.62, 30, FontFamily.SERIF, true, NAVY, 0),
			text("intro", "This certifies that", 0.32, 0.36, 0.62, 12, FontFamily.SANS, false, GREY, 0),
			text("name", "{{candidateName}}", 0.32, 0.395, 0.62, 48, FontFamily.SCRIPT, false, NAVY, 0),
			text("body", "passed this exam on {{examDate}} with a score of {{score}}, above the required {{passingScore}}.", 0.32, 0.565,
					0.56, 12.5, FontFamily.SANS, false, "#3B4458", 0),
			text("teacher", "{{teacherName}}", 0.32, 0.76, 0.32, 14, FontFamily.SERIF, true, NAVY, 0),
			text("role", "Instructor, {{institution}}", 0.32, 0.8, 0.32, 10, FontFamily.SANS, false, GREY, 0),
			new CertificateField("qr", FieldType.QR, null, 0.822, 0.655, 0.105, 10, FontFamily.SANS, false, NAVY, Align.LEFT, 0),
			text("id", "Certificate ID {{certificateId}}", 0.6, 0.845, 0.327, 8.5, FontFamily.SANS, true, NAVY, 0, Align.RIGHT),
			text("verify", "Verify at {{verifyUrl}}", 0.5, 0.875, 0.427, 7.5, FontFamily.SANS, false, GREY, 0, Align.RIGHT));

	private static CertificateField text(String id, String text, double x, double y, double width, double size, FontFamily font, boolean bold,
			String color, double spacing) {
		return text(id, text, x, y, width, size, font, bold, color, spacing, Align.LEFT);
	}

	private static CertificateField text(String id, String text, double x, double y, double width, double size, FontFamily font, boolean bold,
			String color, double spacing, Align align) {
		return new CertificateField(id, FieldType.TEXT, text, x, y, width, size, font, bold, color, align, spacing);
	}

}
