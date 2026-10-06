package com.proctorlab.platform.certificate;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.attempt.AttemptChanged;
import com.proctorlab.platform.attempt.AttemptScored;
import com.proctorlab.platform.exam.ExamResultChanged;

/**
 * When a certificate may have been earned: an attempt was submitted, its coding task was graded, or the exam's passing score
 * changed. After the change is saved, on its own thread: a certificate problem never undoes a submission or a grading.
 */
@Component
class CertificateEvents {

	private final Certificates certificates;

	CertificateEvents(Certificates certificates) {
		this.certificates = certificates;
	}

	@ApplicationModuleListener
	void on(AttemptChanged changed) {
		certificates.evaluate(changed.attemptId());
	}

	@ApplicationModuleListener
	void on(AttemptScored scored) {
		certificates.evaluate(scored.attemptId());
	}

	@ApplicationModuleListener
	void on(ExamResultChanged changed) {
		certificates.evaluateExam(changed.examId(), changed.institutionId());
	}

}
