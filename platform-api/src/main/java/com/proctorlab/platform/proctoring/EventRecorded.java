package com.proctorlab.platform.proctoring;

import java.util.UUID;

/** A proctoring event was stored: the dashboard shows it once the transaction commits. {@code recordedNanos} is {@link System#nanoTime()} when it was stored. */
record EventRecorded(UUID eventId, UUID attemptId, String institutionId, long recordedNanos) {
}
