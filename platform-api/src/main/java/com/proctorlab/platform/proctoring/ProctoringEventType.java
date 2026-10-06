package com.proctorlab.platform.proctoring;

/** What can happen during a monitored exam, with its severity and who may report it. */
public enum ProctoringEventType {

	/** A screen was plugged in (data: displays). */
	DISPLAY_ADDED(Severity.HIGH, EventSource.CLIENT),
	/** A screen was removed (data: displays). */
	DISPLAY_REMOVED(Severity.INFO, EventSource.CLIENT),
	/** A blocked program started (data: apps). */
	PROHIBITED_PROCESS(Severity.HIGH, EventSource.CLIENT),
	/** The blocked programs reported before are closed again (data: apps). */
	PROHIBITED_PROCESS_CLOSED(Severity.INFO, EventSource.CLIENT),
	/** The exam window lost the focus (another window came to the front). */
	FOCUS_LOST(Severity.MEDIUM, EventSource.CLIENT),
	FOCUS_RETURNED(Severity.INFO, EventSource.CLIENT),
	/** A blocked shortcut was pressed, e.g. Print Screen or the developer tools (data: shortcut). */
	SHORTCUT_BLOCKED(Severity.LOW, EventSource.CLIENT),
	/** The candidate tried to close the Secure Client before submitting. */
	EXIT_ATTEMPT(Severity.LOW, EventSource.CLIENT),
	/** No face in front of the camera for 3 s or more (data: since). */
	FACE_MISSING(Severity.HIGH, EventSource.CLIENT),
	/** A face is back after FACE_MISSING (data: missingSeconds). */
	FACE_RETURNED(Severity.INFO, EventSource.CLIENT),
	/** More than one face in front of the camera (data: faces). */
	MULTIPLE_FACES(Severity.HIGH, EventSource.CLIENT),
	/** A phone in front of the camera (data: confidence). */
	PHONE_DETECTED(Severity.HIGH, EventSource.CLIENT),
	/** Headphones or earbuds on or near the candidate's head (data: confidence); the detector can be wrong, a person decides. */
	HEADPHONES_DETECTED(Severity.MEDIUM, EventSource.CLIENT),
	/** Another device in view: a television or monitor, a remote control, a second computer (data: device, confidence). */
	DEVICE_DETECTED(Severity.MEDIUM, EventSource.CLIENT),
	/** The candidate looked away from the screen for 5 s or more (data: direction, seconds). */
	GAZE_AWAY(Severity.MEDIUM, EventSource.CLIENT),
	/** The camera stopped delivering images (unplugged, or taken by another program). */
	CAMERA_UNAVAILABLE(Severity.HIGH, EventSource.CLIENT),
	CAMERA_RESTORED(Severity.INFO, EventSource.CLIENT),

	/** No batch for longer than the heartbeat timeout (data: lastSeenAt). */
	HEARTBEAT_MISSED(Severity.HIGH, EventSource.SERVER),
	/** Batches arrive again after a HEARTBEAT_MISSED (data: silentSeconds). */
	HEARTBEAT_RESUMED(Severity.INFO, EventSource.SERVER),
	/** Batches are missing: numbers were skipped (data: missingFrom, missingTo). */
	SEQUENCE_GAP(Severity.MEDIUM, EventSource.SERVER),
	/** A proctor warned the candidate (data: text). */
	WARNING_SENT(Severity.INFO, EventSource.SERVER),
	/** A proctor ended the attempt (data: reason). */
	ATTEMPT_TERMINATED(Severity.INFO, EventSource.SERVER),
	/** Monitoring started again during the exam: the Secure Client was restarted (data: epoch). */
	CLIENT_RESTARTED(Severity.MEDIUM, EventSource.SERVER);

	private final Severity severity;

	private final EventSource source;

	ProctoringEventType(Severity severity, EventSource source) {
		this.severity = severity;
		this.source = source;
	}

	public Severity severity() {
		return severity;
	}

	/** Whether the Secure Client may report it; the others are only raised by the server. */
	public boolean reportedByClient() {
		return source == EventSource.CLIENT;
	}

}
