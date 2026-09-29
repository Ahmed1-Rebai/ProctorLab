package com.proctorlab.platform.exam;

/** How strictly the exam is proctored. */
public enum SecurityLevel {

	/** Web browser only: tab, focus and camera checks. For quizzes and low-stakes exams. */
	BROWSER,

	/** ProctorLab Secure Client: adds display, process and virtual-machine checks and kiosk mode. */
	SECURE_CLIENT

}
