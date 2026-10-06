package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** JSON shapes of prices and payments. Amounts are in the price list's currency, VAT excluded unless named total. */
public final class BillingApi {

	private BillingApi() {
	}

	/** One line of a quote: what, how it is computed, and its amount (negative for a discount). */
	public record QuoteLine(String label, String detail, BigDecimal amount) {
	}

	/**
	 * What a session costs: {@code workload} is the coding environment's template (NONE: no coding task); the exam's time
	 * allowed is billed as {@code billedMinutes}; {@code perCandidate} before discounts.
	 */
	public record Quote(String currency, String workload, String workloadLabel, BigDecimal memoryGb, int durationMinutes,
			int billedMinutes, int candidates, boolean secureClient, BigDecimal perCandidate, List<QuoteLine> lines, BigDecimal subtotal,
			BigDecimal vatRate, BigDecimal vat, BigDecimal total) {
	}

	public record WorkloadRate(String id, String label, BigDecimal memoryGb, BigDecimal perCandidateHour) {
	}

	/** The public price list. */
	public record PriceListView(String currency, BigDecimal vatRate, BigDecimal platformPerCandidate, BigDecimal secureClientPerCandidate,
			BigDecimal perGbHour, int durationStepMinutes, int freeCandidates, List<WorkloadRate> workloads,
			List<BillingProperties.Discount> discounts) {
	}

	/** Any exam, for the public calculator: {@code workload} is a template or NONE. */
	public record EstimateRequest(
			@NotBlank @Pattern(regexp = "NONE|JAVA_MAVEN|PYTHON|NODE|CPP") String workload,
			@Min(5) @Max(600) int durationMinutes,
			@Min(1) @Max(100000) int candidates,
			boolean secureClient) {
	}

	/** An exam's estimate, with the organization's plan (CONTRACT: nothing to pay here) and whether its first session is free. */
	public record ExamEstimate(Quote quote, String plan, boolean firstSession) {
	}

	/**
	 * What a session owes now. {@code status}: CONTRACT (billed outside the platform), NO_CANDIDATES (nothing to price yet),
	 * FREE (the first session's free candidates cover it), PAID, or DUE ({@code due} is what is left to pay, VAT included).
	 * {@code seats}: how many candidates may start (-1: no limit).
	 */
	public record SessionBilling(String status, String plan, Quote quote, BigDecimal paid, BigDecimal dueAmount, BigDecimal dueVat,
			BigDecimal due, int seats, List<PaymentSummary> payments) {
	}

	public record PaymentSummary(UUID id, String status, UUID sessionId, String sessionTitle, BigDecimal total, String currency,
			@Nullable String invoiceNumber, @Nullable String card, Instant createdAt, @Nullable Instant paidAt) {
	}

	/**
	 * A payment, as the checkout shows it: what it pays for (the session's quote, less what was already paid), the
	 * organization billed, and how it stands. {@code testCards}: the cards to use when no money moves.
	 */
	public record PaymentView(UUID id, String status, UUID sessionId, String sessionTitle, String examTitle, String organization,
			@Nullable String billingEmail, Quote quote, BigDecimal previouslyPaid, BigDecimal amount, BigDecimal vat, BigDecimal total,
			String currency, int seats, @Nullable String card, @Nullable String failureReason, @Nullable String invoiceNumber,
			@Nullable Instant paidAt, boolean testMode, List<PaymentProvider.TestCard> testCards) {
	}

	/** A card, for the test gateway (a real provider takes it on its own form). */
	public record CardRequest(
			@NotBlank @Size(max = 30) String number,
			@NotBlank @Size(max = 7) String expiry,
			@NotBlank @Size(max = 4) String cvc,
			@NotBlank @Size(max = 100) String holder) {
	}

	public record ConfirmRequest(@NotBlank @Size(max = 12) String code) {
	}

	/** The organization's plan and its payments. */
	public record BillingOverview(String organization, String plan, @Nullable String billingEmail, String currency,
			List<PaymentSummary> payments) {
	}

	/** One of the organization's exams, for this many candidates (before scheduling a session). */
	public record ExamEstimateRequest(@Min(1) @Max(100000) int candidates) {
	}

}
