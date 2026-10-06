package com.proctorlab.platform.exam;

import org.jspecify.annotations.Nullable;

/** {@code exams.proctoring_config}: the exam's settings, as JSON: its check-in, and its pass mark and certificate. */
record ProctoringConfig(@Nullable CheckInPolicy checkIn, @Nullable ResultPolicy result) {

	CheckInPolicy checkInOrDefault() {
		return checkIn == null ? CheckInPolicy.DEFAULT : checkIn;
	}

	ResultPolicy resultOrNone() {
		return result == null ? ResultPolicy.NONE : result;
	}

}
