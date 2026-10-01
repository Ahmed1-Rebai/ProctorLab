package com.proctorlab.platform.grading;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.contracts.GradeFinished;
import com.proctorlab.contracts.Messaging;

/** What the Runner Node reports about grading. Serves every institution; the message names its own. */
@Component
@RabbitListener(queues = Messaging.API_GRADING_EVENTS_QUEUE)
class GradingEvents {

	private final GradingService grading;

	GradingEvents(GradingService grading) {
		this.grading = grading;
	}

	@RabbitHandler
	@Transactional
	void on(GradeFinished finished) {
		grading.onFinished(finished);
	}

}
