package com.proctorlab.platform.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import com.proctorlab.platform.billing.BillingApi.PriceListView;
import com.proctorlab.platform.billing.BillingApi.Quote;
import com.proctorlab.platform.billing.BillingApi.QuoteLine;
import com.proctorlab.platform.billing.BillingApi.WorkloadRate;
import com.proctorlab.platform.billing.BillingProperties.Discount;

/**
 * The price of a session. Per candidate: the platform, plus the coding environment's workload (its measured memory, in GB)
 * over the exam's time allowed, plus the Secure Client's checks; times the candidates; less a volume discount and, on an
 * organization's first session, its free candidates; plus VAT. Amounts are kept to the millime (three decimals).
 */
@Component
public class PriceList {

	static final String NONE = "NONE";

	private static final java.util.Map<String, String> LABELS = java.util.Map.of(
			"JAVA_MAVEN", "Java with Maven", "PYTHON", "Python", "NODE", "Node.js", "CPP", "C and C++", NONE, "Questions only, no coding environment");

	private final BillingProperties p;

	PriceList(BillingProperties properties) {
		this.p = properties;
	}

	/** What one hour of a candidate's workspace costs with this template (NONE: an exam without one). */
	BigDecimal perCandidateHour(String workload) {
		if (NONE.equals(workload)) {
			return p.noWorkspacePerHour();
		}
		return memory(workload).multiply(p.perGbHour()).setScale(4, RoundingMode.HALF_UP);
	}

	private BigDecimal memory(String workload) {
		BigDecimal memory = p.templateMemoryGb().get(workload);
		if (memory == null) {
			throw new IllegalArgumentException("Unknown workload " + workload);
		}
		return memory;
	}

	/** The time allowed, rounded up to the billing step. */
	int billedMinutes(int durationMinutes) {
		int step = p.durationStepMinutes();
		return Math.max(step, (durationMinutes + step - 1) / step * step);
	}

	/**
	 * @param freeCandidates how many of the candidates are free (an organization's first session), 0 otherwise
	 */
	public Quote quote(String workload, int durationMinutes, int candidates, boolean secureClient, int freeCandidates) {
		int minutes = billedMinutes(durationMinutes);
		BigDecimal hours = BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
		BigDecimal count = BigDecimal.valueOf(candidates);
		BigDecimal hourly = perCandidateHour(workload);
		List<QuoteLine> lines = new ArrayList<>();
		BigDecimal platform = money(p.platformPerCandidate().multiply(count));
		lines.add(new QuoteLine("Platform", "%d candidates × %s".formatted(candidates, amount(p.platformPerCandidate())), platform));
		BigDecimal environment = money(hourly.multiply(hours).multiply(count));
		String duration = hoursText(minutes);
		lines.add(NONE.equals(workload)
				? new QuoteLine(LABELS.get(NONE), "%d candidates × %s × %s per hour".formatted(candidates, duration, amount(hourly)), environment)
				: new QuoteLine("Coding environment: " + LABELS.get(workload), "%d candidates × %s × %s per hour (%s GB × %s per GB-hour)"
					.formatted(candidates, duration, amount(hourly), memory(workload).stripTrailingZeros().toPlainString(), amount(p.perGbHour())),
						environment));
		BigDecimal secure = BigDecimal.ZERO;
		if (secureClient) {
			secure = money(p.secureClientPerCandidate().multiply(count));
			lines.add(new QuoteLine("Secure Client: identity, room and device checks",
					"%d candidates × %s".formatted(candidates, amount(p.secureClientPerCandidate())), secure));
		}
		BigDecimal gross = platform.add(environment).add(secure);
		BigDecimal perCandidate = money(p.platformPerCandidate().add(hourly.multiply(hours)).add(secureClient ? p.secureClientPerCandidate() : BigDecimal.ZERO));

		Discount discount = p.discounts().stream().filter(d -> candidates >= d.fromCandidates())
			.max(Comparator.comparingInt(Discount::fromCandidates)).orElse(null);
		BigDecimal net = gross;
		if (discount != null) {
			BigDecimal off = money(gross.multiply(BigDecimal.valueOf(discount.percent())).divide(BigDecimal.valueOf(100)));
			lines.add(new QuoteLine("Volume discount", "%d %% from %d candidates".formatted(discount.percent(), discount.fromCandidates()),
					off.negate()));
			net = net.subtract(off);
		}
		int free = Math.min(freeCandidates, candidates);
		if (free > 0) {
			BigDecimal off = money(net.multiply(BigDecimal.valueOf(free)).divide(count, 6, RoundingMode.HALF_UP));
			lines.add(new QuoteLine("Welcome offer", "your first session: %d candidates free".formatted(free), off.negate()));
			net = net.subtract(off);
		}
		BigDecimal vat = money(net.multiply(p.vatRate()));
		return new Quote(p.currency(), workload, LABELS.get(workload), NONE.equals(workload) ? BigDecimal.ZERO : memory(workload), durationMinutes,
				minutes, candidates, secureClient, perCandidate, lines, net, p.vatRate(), vat, net.add(vat));
	}

	PriceListView view() {
		List<WorkloadRate> workloads = new ArrayList<>();
		for (String template : List.of("JAVA_MAVEN", "NODE", "CPP", "PYTHON")) {
			workloads.add(new WorkloadRate(template, LABELS.get(template), memory(template), money(perCandidateHour(template))));
		}
		workloads.add(new WorkloadRate(NONE, LABELS.get(NONE), BigDecimal.ZERO, money(p.noWorkspacePerHour())));
		return new PriceListView(p.currency(), p.vatRate(), p.platformPerCandidate(), p.secureClientPerCandidate(), p.perGbHour(),
				p.durationStepMinutes(), p.freeCandidates(), workloads, p.discounts());
	}

	int freeCandidates() {
		return p.freeCandidates();
	}

	static BigDecimal money(BigDecimal value) {
		return value.setScale(3, RoundingMode.HALF_UP);
	}

	private String amount(BigDecimal value) {
		return money(value).toPlainString() + " " + p.currency();
	}

	private static String hoursText(int minutes) {
		return minutes % 60 == 0 ? (minutes / 60) + " h" : "%d h %02d".formatted(minutes / 60, minutes % 60);
	}

}
