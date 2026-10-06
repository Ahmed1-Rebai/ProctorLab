package com.proctorlab.platform.exam;

import org.jspecify.annotations.Nullable;

/** {@code exams.proctoring_config}: the exam's proctoring settings, as JSON. */
record ProctoringConfig(@Nullable CheckInPolicy checkIn) {

	CheckInPolicy checkInOrDefault() {
		return checkIn == null ? CheckInPolicy.DEFAULT : checkIn;
	}

}
