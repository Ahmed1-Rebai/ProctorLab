package com.proctorlab.platform.billing;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A test payment gateway: no money moves. It checks the card as a gateway would (Luhn checksum, expiry, CVC) and answers
 * after a short delay, like a real one, according to the test card used. Any other number is refused: this is not where a
 * real card should be typed.
 */
@Component
class TestCardProvider implements PaymentProvider {

	static final String SUCCEEDS = "4242424242424242";

	static final String DECLINED = "4000000000000002";

	static final String INSUFFICIENT_FUNDS = "4000000000009995";

	static final String NEEDS_CODE = "4000002760003184";

	/** The code the "bank" expects for {@link #NEEDS_CODE}. */
	static final String CODE = "123456";

	static final List<TestCard> CARDS = List.of(
			new TestCard("4242 4242 4242 4242", "Paid"),
			new TestCard("4000 0027 6000 3184", "Asks for a code from the bank: 123456"),
			new TestCard("4000 0000 0000 0002", "Declined"),
			new TestCard("4000 0000 0000 9995", "Insufficient funds"));

	private final Clock clock;

	private final long delayMillis;

	TestCardProvider(Clock clock, @Value("${proctorlab.billing.test-gateway-delay:400ms}") java.time.Duration delay) {
		this.clock = clock;
		this.delayMillis = delay.toMillis();
	}

	@Override
	public String name() {
		return "test";
	}

	@Override
	public boolean testMode() {
		return true;
	}

	@Override
	public Charge charge(ChargeRequest request) {
		pause();
		String number = request.number().replaceAll("[\\s-]", "");
		String last4 = number.length() >= 4 ? number.substring(number.length() - 4) : number;
		String brand = brand(number);
		if (!number.matches("\\d{12,19}") || !luhn(number)) {
			return failed(brand, last4, "This card number is not valid.");
		}
		if (!request.cvc().matches("\\d{3,4}")) {
			return failed(brand, last4, "The security code (CVC) is not valid.");
		}
		YearMonth expiry = expiry(request.expiry());
		if (expiry == null) {
			return failed(brand, last4, "The expiry date is not valid: use MM/YY.");
		}
		if (expiry.isBefore(YearMonth.from(clock.instant().atZone(ZoneOffset.UTC)))) {
			return failed(brand, last4, "This card has expired.");
		}
		return switch (number) {
			case SUCCEEDS -> new Charge(Outcome.SUCCEEDED, "ch_" + UUID.randomUUID().toString().replace("-", ""), brand, last4, null);
			case NEEDS_CODE -> new Charge(Outcome.REQUIRES_ACTION, "chl_" + UUID.randomUUID().toString().replace("-", ""), brand, last4, null);
			case DECLINED -> failed(brand, last4, "Your card was declined. Try another card.");
			case INSUFFICIENT_FUNDS -> failed(brand, last4, "Your card has insufficient funds. Try another card.");
			default -> failed(brand, last4, "This is a test checkout, no money moves: use one of the test cards shown.");
		};
	}

	@Override
	public Charge confirm(String reference, String code) {
		pause();
		if (!reference.startsWith("chl_")) {
			return new Charge(Outcome.FAILED, reference, null, null, "This payment needs no code.");
		}
		return CODE.equals(code.strip())
				? new Charge(Outcome.SUCCEEDED, "ch_" + reference.substring(4), null, null, null)
				: new Charge(Outcome.FAILED, reference, null, null, "The code is not right. Pay again to get a new one.");
	}

	private static Charge failed(String brand, String last4, String reason) {
		return new Charge(Outcome.FAILED, null, brand, last4, reason);
	}

	private void pause() {
		if (delayMillis > 0) {
			try {
				Thread.sleep(delayMillis);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	static boolean luhn(String number) {
		int sum = 0;
		boolean twice = false;
		for (int i = number.length() - 1; i >= 0; i--) {
			int digit = number.charAt(i) - '0';
			if (twice) {
				digit *= 2;
				if (digit > 9) {
					digit -= 9;
				}
			}
			sum += digit;
			twice = !twice;
		}
		return sum % 10 == 0;
	}

	static String brand(String number) {
		if (number.startsWith("4")) {
			return "Visa";
		}
		if (number.matches("5[1-5].*|2(2[2-9]|[3-6]\\d|7[01]|720).*")) {
			return "Mastercard";
		}
		if (number.matches("3[47].*")) {
			return "American Express";
		}
		return "Card";
	}

	/** "12/29" or "12/2029". */
	static YearMonth expiry(String text) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s*(\\d{1,2})\\s*/\\s*(\\d{2}|\\d{4})\\s*").matcher(text);
		if (!m.matches()) {
			return null;
		}
		int month = Integer.parseInt(m.group(1));
		int year = Integer.parseInt(m.group(2));
		if (month < 1 || month > 12) {
			return null;
		}
		return YearMonth.of(year < 100 ? 2000 + year : year, month);
	}

}
