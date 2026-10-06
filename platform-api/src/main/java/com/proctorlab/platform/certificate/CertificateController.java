package com.proctorlab.platform.certificate;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.proctorlab.platform.certificate.CertificateApi.CertificateView;
import com.proctorlab.platform.certificate.CertificateApi.IssuedCertificate;
import com.proctorlab.platform.certificate.CertificateApi.CertificateTemplateRequest;
import com.proctorlab.platform.certificate.CertificateApi.CertificateTemplateView;
import com.proctorlab.platform.certificate.CertificateApi.Verification;
import com.proctorlab.platform.common.NotFoundException;

/**
 * Certificates: teachers design an exam's template; candidates get theirs; anyone with a certificate's ID can check it and
 * download its PDF (the ID is the holder's to share, as with professional certifications).
 */
@RestController
class CertificateController {

	private final CertificateTemplates templates;

	private final Certificates certificates;

	CertificateController(CertificateTemplates templates, Certificates certificates) {
		this.templates = templates;
		this.certificates = certificates;
	}

	// ── Teachers: the exam's template ──

	@GetMapping("/api/exams/{id}/certificate-template")
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	CertificateTemplateView template(@PathVariable UUID id) {
		return templates.view(id);
	}

	@PutMapping("/api/exams/{id}/certificate-template")
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	CertificateTemplateView saveTemplate(@PathVariable UUID id, @Valid @RequestBody CertificateTemplateRequest request) {
		return templates.save(id, request.fields());
	}

	/** A PNG, JPEG or PDF design as the background (at most 8 MB). */
	@PostMapping(path = "/api/exams/{id}/certificate-template/background", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	CertificateTemplateView uploadBackground(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws IOException {
		return templates.upload(id, file.getBytes());
	}

	/** Back to the built-in design. */
	@DeleteMapping("/api/exams/{id}/certificate-template/background")
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	CertificateTemplateView removeBackground(@PathVariable UUID id) {
		return templates.useBuiltIn(id);
	}

	/** The background as an image, for the editor. */
	@GetMapping("/api/exams/{id}/certificate-template/background")
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	ResponseEntity<byte[]> background(@PathVariable UUID id) {
		CertificateTemplates.Image image = templates.backgroundImage(id);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.type())).cacheControl(CacheControl.noCache()).body(image.bytes());
	}

	/** The certificate with sample values. */
	@GetMapping(path = "/api/exams/{id}/certificate-template/preview", produces = MediaType.APPLICATION_PDF_VALUE)
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	ResponseEntity<byte[]> preview(@PathVariable UUID id) {
		return pdf(templates.preview(id), "certificate-preview.pdf", false);
	}

	/** The certificates issued in a session. */
	@GetMapping("/api/sessions/{id}/certificates")
	@PreAuthorize("hasAnyRole('teacher', 'admin', 'proctor')")
	List<IssuedCertificate> forSession(@PathVariable UUID id) {
		return certificates.forSession(id);
	}

	// ── Candidates ──

	@GetMapping("/api/my/certificates")
	List<CertificateView> mine() {
		return certificates.mine();
	}

	/** The certificate of one of my attempts (404 while there is none: not passed, or the score is not final yet). */
	@GetMapping("/api/attempts/{id}/certificate")
	CertificateView forAttempt(@PathVariable UUID id) {
		return certificates.forMyAttempt(id)
			.orElseThrow(() -> new NotFoundException("No certificate", "This attempt has no certificate."));
	}

	// ── Anyone with the ID ──

	@GetMapping("/api/certificates/{code}")
	Verification verify(@PathVariable String code) {
		return certificates.verify(code);
	}

	@GetMapping(path = "/api/certificates/{code}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	ResponseEntity<byte[]> download(@PathVariable String code) {
		return pdf(certificates.pdf(code), "certificate-" + code.strip().toUpperCase(java.util.Locale.ROOT) + ".pdf", true);
	}

	private static ResponseEntity<byte[]> pdf(byte[] bytes, String name, boolean attachment) {
		ContentDisposition disposition = (attachment ? ContentDisposition.attachment() : ContentDisposition.inline()).filename(name).build();
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
			.body(bytes);
	}

}
