package com.proctorlab.platform.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.certificate.CertificateIssued;

/** Tells a candidate they earned a certificate, with its verification link. After it is saved, on its own thread. */
@Component
class CertificateMailer {

	private static final Logger log = LoggerFactory.getLogger(CertificateMailer.class);

	private final JavaMailSender mail;

	private final String webUrl;

	private final String from;

	CertificateMailer(JavaMailSender mail, @Value("${proctorlab.web-url}") String webUrl, @Value("${proctorlab.mail-from}") String from) {
		this.mail = mail;
		this.webUrl = webUrl;
		this.from = from;
	}

	@ApplicationModuleListener
	void on(CertificateIssued issued) {
		if (issued.email() == null || issued.email().isBlank()) {
			return;
		}
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(issued.email());
		message.setSubject("Your certificate: " + issued.examTitle());
		message.setText("""
				Hello %s,

				Congratulations: you passed "%s" and earned a certificate.

				Download it, or share this link so that anyone can check it is genuine:
				%s

				Certificate ID: %s
				Your certificates are also on your ProctorLab home page: %s
				""".formatted(issued.candidateName(), issued.examTitle(), issued.verifyUrl(), issued.code(), webUrl));
		try {
			mail.send(message);
		}
		catch (MailException exception) {
			log.warn("Could not send certificate {} to its holder: {}", issued.code(), exception.getMessage());
		}
	}

}
