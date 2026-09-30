package com.proctorlab.platform.proctoring;

import java.util.UUID;

/** A seat changed without a new event (a check-in was submitted or rejected): the dashboard refreshes it. */
record SeatChanged(UUID attemptId, String institutionId) {
}
