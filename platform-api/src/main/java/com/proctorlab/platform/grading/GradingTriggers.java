package com.proctorlab.platform.grading;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.workspace.WorkspaceArchived;

/**
 * Starts the grading of a candidate's work as soon as their workspace was frozen and archived. The
 * workspace module records the event with its transaction, so it is not lost if the API restarts.
 */
@Component
class GradingTriggers {

	private final GradingService grading;

	GradingTriggers(GradingService grading) {
		this.grading = grading;
	}

	@ApplicationModuleListener
	void on(WorkspaceArchived archived) {
		grading.gradeArchived(archived);
	}

}
