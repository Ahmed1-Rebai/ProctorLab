package com.proctorlab.platform.account;

/** What kind of organization runs the exams: the app's wording follows it. */
public enum OrganizationType {
	/** A school or a university: teachers and students. */
	UNIVERSITY,
	/** A company testing developers it may hire: recruiters and candidates. */
	COMPANY,
	/** A certification or training centre: examiners and candidates. */
	CERTIFICATION,
	/** An independent trainer: trainers and learners. */
	TRAINER
}
