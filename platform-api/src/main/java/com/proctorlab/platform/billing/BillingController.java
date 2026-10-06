package com.proctorlab.platform.billing;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.proctorlab.platform.billing.BillingApi.BillingOverview;
import com.proctorlab.platform.billing.BillingApi.CardRequest;
import com.proctorlab.platform.billing.BillingApi.ConfirmRequest;
import com.proctorlab.platform.billing.BillingApi.PaymentView;
import com.proctorlab.platform.billing.BillingApi.SessionBilling;

/** Paying for sessions: what one owes, its checkout, and the organization's invoices. For the people who create exams. */
@RestController
@PreAuthorize("hasAnyRole('teacher', 'admin')")
class BillingController {

	private final Payments payments;

	BillingController(Payments payments) {
		this.payments = payments;
	}

	@GetMapping("/api/sessions/{id}/billing")
	SessionBilling session(@PathVariable UUID id) {
		return payments.state(id);
	}

	/** A payment for what the session owes now; the checkout page then takes the card. */
	@PostMapping("/api/sessions/{id}/checkout")
	@ResponseStatus(HttpStatus.CREATED)
	PaymentView checkout(@PathVariable UUID id) {
		return payments.checkout(id);
	}

	@GetMapping("/api/payments/{id}")
	PaymentView payment(@PathVariable UUID id) {
		return payments.payment(id);
	}

	@PostMapping("/api/payments/{id}/pay")
	PaymentView pay(@PathVariable UUID id, @Valid @RequestBody CardRequest card) {
		return payments.pay(id, card);
	}

	@PostMapping("/api/payments/{id}/confirm")
	PaymentView confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmRequest request) {
		return payments.confirm(id, request.code());
	}

	@GetMapping("/api/billing")
	BillingOverview overview() {
		return payments.overview();
	}

	@GetMapping(path = "/api/billing/invoices/{paymentId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	ResponseEntity<byte[]> invoice(@PathVariable UUID paymentId) {
		Payments.Invoice invoice = payments.invoice(paymentId);
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(invoice.number() + ".pdf").build().toString())
			.body(invoice.pdf());
	}

}
