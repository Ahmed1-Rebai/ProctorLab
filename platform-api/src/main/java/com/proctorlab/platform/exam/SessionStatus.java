package com.proctorlab.platform.exam;

import java.time.Instant;

/** Where a session stands relative to its window. */
public enum SessionStatus {

	SCHEDULED, OPEN, CLOSED;

	static SessionStatus at(Instant now, Instant startsAt, Instant endsAt) {
		if (now.isBefore(startsAt)) {
			return SCHEDULED;
		}
		return now.isBefore(endsAt) ? OPEN : CLOSED;
	}

}
