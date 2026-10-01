package com.proctorlab.platform.grading;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What keeps grading going without anyone asking: candidates who never opened a workspace (nothing
 * to run: zero), archives whose event was lost, and gradings the runner never answered. Each job
 * is scheduled and transactional on its own, because the commands they publish only leave when
 * their transaction commits. Tests turn the schedule off and call them.
 */
@Component
class GradingJobs {

	private final GradingService grading;

	GradingJobs(GradingService grading) {
		this.grading = grading;
	}

	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int gradeUngraded() {
		return grading.gradeUngraded();
	}

	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int expireStuck() {
		return grading.expireStuck();
	}

}
