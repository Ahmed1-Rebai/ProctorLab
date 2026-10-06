package com.proctorlab.platform.notification;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.billing.SessionPaid;

/** The receipt of a session's payment, to the organization's billing email. After it is saved, on its own thread. */
@Component
class PaymentMailer {

	private static final Logger log = LoggerFactory.getLogger(PaymentMailer.class);

	private final JavaMailSender mail;

	private final String webUrl;

	private final String from;

	PaymentMailer(JavaMailSender mail, @Value("${proctorlab.web-url}") String webUrl, @Value("${proctorlab.mail-from}") String from) {
		this.mail = mail;
		this.webUrl = webUrl;
		this.from = from;
	}

	@ApplicationModuleListener
	void on(SessionPaid paid) {
		if (paid.billingEmail() == null || paid.billingEmail().isBlank()) {
			return;
		}
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(paid.billingEmail());
		message.setSubject("Receipt " + paid.invoiceNumber() + ": " + paid.sessionTitle());
		message.setText("""
				Hello,

				We received %s %s for the session "%s" of %s. Its candidates can now start when it opens.

				Invoice: %s
				Download it from your organization's billing page: %s/billing

				Thank you for using ProctorLab.
				""".formatted(String.format(Locale.ENGLISH, "%,.3f", paid.total()), paid.currency(), paid.sessionTitle(), paid.organization(),
				paid.invoiceNumber(), webUrl));
		try {
			mail.send(message);
		}
		catch (MailException exception) {
			log.warn("Could not send the receipt {}: {}", paid.invoiceNumber(), exception.getMessage());
		}
	}

}
