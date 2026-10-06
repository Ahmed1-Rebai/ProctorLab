package com.proctorlab.platform.billing;

import java.math.BigDecimal;

/**
 * Who moves the money: the built-in test gateway ({@link TestCardProvider}) here. A real one (Stripe, Konnect…) implements the
 * same two calls; there, the card is typed on the provider's own form and never reaches the API.
 */
interface PaymentProvider {

	String name();

	/** Whether no money moves (the checkout then shows the test cards). */
	boolean testMode();

	Charge charge(ChargeRequest request);

	/** The second step of a charge that asked for one (a code sent by the bank, as 3-D Secure does). */
	Charge confirm(String reference, String code);

	record ChargeRequest(BigDecimal total, String currency, String number, String expiry, String cvc, String holder, String description) {
	}

	enum Outcome {
		SUCCEEDED, FAILED, REQUIRES_ACTION
	}

	record Charge(Outcome outcome, String reference, String brand, String last4, String failureReason) {
	}

	/** A test card and what it does. */
	record TestCard(String number, String outcome) {
	}

}
