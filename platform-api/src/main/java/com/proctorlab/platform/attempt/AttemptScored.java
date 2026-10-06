package com.proctorlab.platform.attempt;

import java.util.UUID;

/** An attempt's score changed after it was submitted: its coding task was graded (or graded again). */
public record AttemptScored(UUID attemptId, String institutionId) {
}
