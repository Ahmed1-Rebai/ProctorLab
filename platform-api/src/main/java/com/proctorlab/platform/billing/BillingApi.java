package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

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

	/** One of the organization's exams, for this many candidates (before scheduling a session). */
	public record ExamEstimateRequest(@Min(1) @Max(100000) int candidates) {
	}

}
