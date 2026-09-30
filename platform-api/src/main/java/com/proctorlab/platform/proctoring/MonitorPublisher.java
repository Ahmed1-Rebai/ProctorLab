package com.proctorlab.platform.proctoring;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.proctorlab.platform.attempt.AttemptChanged;
import com.proctorlab.platform.proctoring.MonitorApi.Alert;
import com.proctorlab.platform.proctoring.MonitorApi.MonitorUpdate;

/**
 * Pushes changes to the dashboards watching a session (/topic/sessions/{id}/monitor), and messages to
 * candidates (/user/queue/messages), once the change is committed.
 */
@Component
class MonitorPublisher {

	private final SimpMessageSendingOperations messaging;

	private final MonitorQueries queries;

	private final Clock clock;

	MonitorPublisher(SimpMessageSendingOperations messaging, MonitorQueries queries, Clock clock) {
		this.messaging = messaging;
		this.queries = queries;
		this.clock = clock;
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(EventRecorded event) {
		publish(event.attemptId(), event.institutionId(), List.of(event.eventId()));
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(SeatChanged event) {
		publish(event.attemptId(), event.institutionId(), List.of());
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(AttemptChanged event) {
		publish(event.attemptId(), event.institutionId(), List.of());
	}

	@TransactionalEventListener(fallbackExecution = true)
	void on(MessageSent sent) {
		messaging.convertAndSendToUser(sent.candidateId(), "/queue/messages", sent.message());
	}

	private void publish(UUID attemptId, String institution, List<UUID> eventIds) {
		queries.sessionOf(attemptId, institution).ifPresent(session -> queries.seat(attemptId, institution, clock.instant())
			.ifPresent(seat -> {
				// Only orange and red flags go to the alert panel; the seat shows the rest.
				List<Alert> alerts = queries.alertsByIds(eventIds, institution).stream()
					.filter(alert -> alert.severity() == Severity.MEDIUM || alert.severity() == Severity.HIGH).toList();
				messaging.convertAndSend("/topic/sessions/" + session + "/monitor", new MonitorUpdate(seat, alerts));
			}));
	}

}
