package com.proctorlab.platform.billing;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.billing.BillingApi.EstimateRequest;
import com.proctorlab.platform.billing.BillingApi.ExamEstimate;
import com.proctorlab.platform.billing.BillingApi.ExamEstimateRequest;
import com.proctorlab.platform.billing.BillingApi.PriceListView;
import com.proctorlab.platform.billing.BillingApi.Quote;

/** The price list and estimates: public (the pricing page), and for an organization's own exams. */
@RestController
class PricingController {

	private final PriceList prices;

	private final Pricing pricing;

	PricingController(PriceList prices, Pricing pricing) {
		this.prices = prices;
		this.pricing = pricing;
	}

	@GetMapping("/api/pricing")
	PriceListView priceList() {
		return prices.view();
	}

	/** Any exam's price (no first-session offer: that depends on the organization). */
	@PostMapping("/api/pricing/estimate")
	Quote estimate(@Valid @RequestBody EstimateRequest request) {
		return prices.quote(request.workload(), request.durationMinutes(), request.candidates(), request.secureClient(), 0);
	}

	@PostMapping("/api/exams/{id}/estimate")
	@PreAuthorize("hasAnyRole('teacher', 'admin')")
	ExamEstimate estimateExam(@PathVariable UUID id, @Valid @RequestBody ExamEstimateRequest request) {
		return pricing.estimateExam(id, request.candidates());
	}

}
