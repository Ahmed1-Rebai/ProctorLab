package com.proctorlab.platform.certificate;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** A candidate earned a certificate (for the email that tells them). */
public record CertificateIssued(String code, UUID attemptId, String institutionId, @Nullable String email, String candidateName,
		String examTitle, String verifyUrl) {
}
