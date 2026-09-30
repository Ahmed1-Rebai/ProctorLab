package com.proctorlab.platform.notification;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.exam.CandidatesInvited;

/**
 * Emails each newly invited candidate. Runs after the invitation is saved, on its own thread, so a
 * mail server problem never undoes the invitation.
 */
@Component
class InvitationMailer {

	private static final Logger log = LoggerFactory.getLogger(InvitationMailer.class);

	private final JavaMailSender mail;

	private final String webUrl;

	private final String from;

	private final DateTimeFormatter when;

	InvitationMailer(JavaMailSender mail, @Value("${proctorlab.web-url}") String webUrl,
			@Value("${proctorlab.mail-from}") String from, @Value("${proctorlab.time-zone}") ZoneId zone) {
		this.mail = mail;
		this.webUrl = webUrl;
		this.from = from;
		this.when = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm (z)", Locale.ENGLISH).withZone(zone);
	}

	@ApplicationModuleListener
	void on(CandidatesInvited invitation) {
		for (String email : invitation.emails()) {
			SimpleMailMessage message = new SimpleMailMessage();
			message.setFrom(from);
			message.setTo(email);
			message.setSubject("Exam invitation: " + invitation.sessionTitle());
			message.setText(body(invitation));
			try {
				mail.send(message);
			}
			catch (MailException exception) {
				log.warn("Could not send the invitation for session {} to {}: {}", invitation.sessionId(), email,
						exception.getMessage());
			}
		}
	}

	private String body(CandidatesInvited invitation) {
		return """
				Hello,

				You are invited to sit "%s" (%s) on ProctorLab.

				Opens:  %s
				Closes: %s
				Time allowed once you start: %d minutes

				Sign in with your institution account at %s
				Your proctor will give you the access code when the session opens.

				Good luck!
				""".formatted(invitation.sessionTitle(), invitation.examTitle(), when.format(invitation.startsAt()),
				when.format(invitation.endsAt()), invitation.durationMinutes(), webUrl);
	}

}
