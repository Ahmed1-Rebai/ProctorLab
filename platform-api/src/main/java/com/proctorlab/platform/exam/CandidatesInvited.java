package com.proctorlab.platform.exam;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Published after candidates are added to a session; the notification module emails them. */
public record CandidatesInvited(UUID sessionId, String sessionTitle, String examTitle, Instant startsAt,
		Instant endsAt, int durationMinutes, List<String> emails) {
}
