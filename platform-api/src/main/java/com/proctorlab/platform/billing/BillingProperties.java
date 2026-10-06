package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code proctorlab.billing.*}: the price list. Every figure is a hypothesis of the business model, tied to the costs measured
 * in the load tests (docs/measurements.md): what a candidate costs is mostly their workspace's memory over the exam's time.
 *
 * @param currency the prices' currency (TND: three decimals, the millime)
 * @param vatRate VAT added to every invoice (19 % in Tunisia)
 * @param platformPerCandidate per candidate and session: the platform itself (grading, storage, camera AI, support)
 * @param perGbHour per candidate-hour and gigabyte of the coding environment's measured peak memory
 * @param noWorkspacePerHour per candidate-hour of an exam without a coding task (no workspace)
 * @param secureClientPerCandidate per candidate of a Secure Client exam (identity and room check, device checks)
 * @param templateMemoryGb each template's measured peak memory with its language server, in GB (the workload)
 * @param durationStepMinutes the exam's time allowed is billed by steps of this many minutes, rounded up
 * @param freeCandidates candidates of an organization's first session that are free
 * @param discounts volume discounts, by number of candidates
 */
@ConfigurationProperties("proctorlab.billing")
public record BillingProperties(String currency, BigDecimal vatRate, BigDecimal platformPerCandidate, BigDecimal perGbHour,
		BigDecimal noWorkspacePerHour, BigDecimal secureClientPerCandidate, Map<String, BigDecimal> templateMemoryGb,
		Integer durationStepMinutes, Integer freeCandidates, List<Discount> discounts) {

	/** From {@code fromCandidates} candidates, {@code percent} off. */
	public record Discount(int fromCandidates, int percent) {
	}

	public BillingProperties {
		currency = currency == null ? "TND" : currency;
		vatRate = vatRate == null ? new BigDecimal("0.19") : vatRate;
		platformPerCandidate = platformPerCandidate == null ? new BigDecimal("0.500") : platformPerCandidate;
		perGbHour = perGbHour == null ? new BigDecimal("0.450") : perGbHour;
		noWorkspacePerHour = noWorkspacePerHour == null ? new BigDecimal("0.050") : noWorkspacePerHour;
		secureClientPerCandidate = secureClientPerCandidate == null ? new BigDecimal("0.300") : secureClientPerCandidate;
		templateMemoryGb = templateMemoryGb == null || templateMemoryGb.isEmpty()
				? Map.of("JAVA_MAVEN", new BigDecimal("0.93"), "NODE", new BigDecimal("0.86"), "CPP", new BigDecimal("0.61"), "PYTHON",
						new BigDecimal("0.49"))
				: templateMemoryGb;
		durationStepMinutes = durationStepMinutes == null ? 15 : durationStepMinutes;
		freeCandidates = freeCandidates == null ? 30 : freeCandidates;
		discounts = discounts == null || discounts.isEmpty() ? List.of(new Discount(50, 10), new Discount(200, 20)) : discounts;
	}

}
