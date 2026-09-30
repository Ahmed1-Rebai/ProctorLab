package com.proctorlab.platform.attempt;

public enum AttemptStatus {

	/** Secure Client exams: waiting for the check-in to be approved. The exam time has not started. */
	CHECKING_IN,

	IN_PROGRESS,

	SUBMITTED,

	/** Ended by a proctor: the answers saved so far are graded, and the exam is marked as ended. */
	TERMINATED

}
