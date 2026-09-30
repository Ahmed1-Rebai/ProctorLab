package com.proctorlab.platform.proctoring;

import java.util.UUID;

/** A proctoring event was stored (or reviewed): the dashboard shows it once the transaction commits. */
record EventRecorded(UUID eventId, UUID attemptId, String institutionId) {
}
