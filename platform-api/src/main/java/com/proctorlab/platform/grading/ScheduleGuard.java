package com.proctorlab.platform.grading;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.exam.SessionScheduling;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * A session of an exam with a coding task is only scheduled when the hidden tests were checked
 * against the teacher's reference solution (this listener runs inside the scheduling, and its
 * refusal cancels it).
 */
@Component
class ScheduleGuard {

	private final GradingService grading;

	ScheduleGuard(GradingService grading) {
		this.grading = grading;
	}

	@EventListener
	void on(SessionScheduling scheduling) {
		grading.requireChecked(scheduling.exam(), CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new));
	}

}
