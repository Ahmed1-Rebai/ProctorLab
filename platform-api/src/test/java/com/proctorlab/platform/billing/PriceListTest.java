package com.proctorlab.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.proctorlab.platform.billing.BillingApi.Quote;
import com.proctorlab.platform.billing.BillingApi.QuoteLine;

/** The price list's arithmetic, with the default (business model) rates. */
class PriceListTest {

	private final PriceList prices = new PriceList(new BillingProperties(null, null, null, null, null, null, null, null, null, null));

	private static BigDecimal tnd(String amount) {
		return new BigDecimal(amount);
	}

	@Test
	void aTwoHourJavaExamInTheSecureClientForAClass() {
		Quote quote = prices.quote("JAVA_MAVEN", 120, 120, true, 0);
		// Per candidate: 0.500 platform + 0.93 GB × 0.450 × 2 h + 0.300 Secure Client.
		assertThat(quote.perCandidate()).isEqualByComparingTo(tnd("1.637"));
		assertThat(quote.lines()).extracting(QuoteLine::amount)
			.containsExactly(tnd("60.000"), tnd("100.440"), tnd("36.000"), tnd("-19.644"));
		assertThat(quote.subtotal()).isEqualByComparingTo(tnd("176.796"));
		assertThat(quote.vat()).isEqualByComparingTo(tnd("33.591"));
		assertThat(quote.total()).isEqualByComparingTo(tnd("210.387"));
		assertThat(quote.lines().get(1).detail()).isEqualTo("120 candidates × 2 h × 0.419 TND per hour (0.93 GB × 0.450 TND per GB-hour)");
	}

	@Test
	void theWorkloadAndTheDurationMakeTheDifference() {
		BigDecimal java = prices.quote("JAVA_MAVEN", 60, 10, false, 0).subtotal();
		BigDecimal python = prices.quote("PYTHON", 60, 10, false, 0).subtotal();
		BigDecimal questions = prices.quote("NONE", 60, 10, false, 0).subtotal();
		assertThat(java).isGreaterThan(python);
		assertThat(python).isGreaterThan(questions);
		assertThat(questions).isEqualByComparingTo(tnd("5.500")); // 10 × (0.500 + 0.050)
		// The time allowed is billed by quarters of an hour, rounded up.
		assertThat(prices.billedMinutes(61)).isEqualTo(75);
		assertThat(prices.billedMinutes(5)).isEqualTo(15);
		assertThat(prices.quote("PYTHON", 70, 10, false, 0).billedMinutes()).isEqualTo(75);
	}

	@Test
	void volumeDiscountsByNumberOfCandidates() {
		assertThat(prices.quote("NONE", 60, 49, false, 0).lines()).noneMatch(l -> l.label().equals("Volume discount"));
		assertThat(prices.quote("NONE", 60, 50, false, 0).lines()).anyMatch(l -> l.detail().equals("10 % from 50 candidates"));
		assertThat(prices.quote("NONE", 60, 250, false, 0).lines()).anyMatch(l -> l.detail().equals("20 % from 200 candidates"));
	}

	@Test
	void theFirstSessionIsFreeUpToThirtyCandidates() {
		assertThat(prices.quote("JAVA_MAVEN", 90, 25, true, 30).total()).isEqualByComparingTo(BigDecimal.ZERO);
		Quote forty = prices.quote("NONE", 60, 40, false, 30);
		// 40 × 0.550 = 22.000, of which 30 candidates free: 5.500 left, plus VAT.
		assertThat(forty.subtotal()).isEqualByComparingTo(tnd("5.500"));
		assertThat(forty.total()).isEqualByComparingTo(tnd("6.545"));
	}

}
