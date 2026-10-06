package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** A session's payment succeeded (for its receipt by email, and the session page). */
public record SessionPaid(UUID paymentId, UUID sessionId, String institutionId, @Nullable String billingEmail, String organization,
		String invoiceNumber, BigDecimal total, String currency, String sessionTitle) {
}
