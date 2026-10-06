package com.proctorlab.platform.certificate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.proctorlab.platform.certificate.CertificateApi.CertificatePlaceholder;

/** The {{placeholders}} a template's text may use, and their replacement. */
final class Placeholders {

	private Placeholders() {
	}

	static final List<CertificatePlaceholder> ALL = List.of(
			new CertificatePlaceholder("candidateName", "Candidate's name", "Amira Ben Salem"),
			new CertificatePlaceholder("studentName", "Candidate's name (the same)", "Amira Ben Salem"),
			new CertificatePlaceholder("candidateEmail", "Candidate's email", "amira@university.tn"),
			new CertificatePlaceholder("examTitle", "Exam", "Java Fundamentals"),
			new CertificatePlaceholder("sessionTitle", "Session", "Final exam, June session"),
			new CertificatePlaceholder("score", "Score, in percent", "86%"),
			new CertificatePlaceholder("points", "Points out of the maximum", "17.2 / 20"),
			new CertificatePlaceholder("passingScore", "Passing score", "70%"),
			new CertificatePlaceholder("examDate", "Day of the exam", "6 October 2026"),
			new CertificatePlaceholder("date", "Day the certificate was issued", "6 October 2026"),
			new CertificatePlaceholder("duration", "Time allowed", "90 minutes"),
			new CertificatePlaceholder("certificateId", "Certificate ID", "PL-7K3M-Q9XD-2F8A-H4TN"),
			new CertificatePlaceholder("verifyUrl", "Verification link", "proctorlab.app/verify/PL-7K3M-Q9XD-2F8A-H4TN"),
			new CertificatePlaceholder("teacherName", "Teacher (the exam's author)", "Dr. Sami Trabelsi"),
			new CertificatePlaceholder("institution", "Institution", "Demo University"));

	/** The preview's values. */
	static Map<String, String> samples() {
		Map<String, String> values = new LinkedHashMap<>();
		ALL.forEach(p -> values.put(p.key(), p.sample()));
		return values;
	}

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z]+)\\s*}}");

	/** The text with each known {{placeholder}} replaced (case does not matter); unknown ones are left as typed. */
	static String fill(String text, Map<String, String> values) {
		Map<String, String> byKey = new LinkedHashMap<>();
		values.forEach((k, v) -> byKey.put(k.toLowerCase(java.util.Locale.ROOT), v));
		Matcher m = PLACEHOLDER.matcher(text);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String value = byKey.get(m.group(1).toLowerCase(java.util.Locale.ROOT));
			m.appendReplacement(out, Matcher.quoteReplacement(value != null ? value : m.group()));
		}
		m.appendTail(out);
		return out.toString();
	}

}
