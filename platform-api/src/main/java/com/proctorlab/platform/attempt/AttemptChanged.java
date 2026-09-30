package com.proctorlab.platform.attempt;

import java.util.UUID;

/** An attempt started, began after its check-in, was submitted or was ended by a proctor. */
public record AttemptChanged(UUID attemptId, UUID sessionId, String institutionId) {
}
