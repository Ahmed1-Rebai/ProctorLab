package com.proctorlab.platform.exam;

import jakarta.validation.constraints.NotNull;

/**
 * How a Secure Client exam's check-in ends. {@code approval}: AUTOMATIC starts the exam as soon as every check passed (a
 * failed or uncertain check still goes to a proctor), PROCTOR waits for a proctor every time. {@code roomScan}: the candidate
 * photographs the four walls and the desk with their phone.
 */
public record CheckInPolicy(@NotNull Approval approval, boolean roomScan) {

	public enum Approval {
		AUTOMATIC, PROCTOR
	}

	/** For new exams: a proctor approves, and the room is scanned. */
	public static final CheckInPolicy DEFAULT = new CheckInPolicy(Approval.PROCTOR, true);

	/** For sessions scheduled before the setting existed: as they were (a proctor approves, no room scan). */
	public static final CheckInPolicy LEGACY = new CheckInPolicy(Approval.PROCTOR, false);

}
