package com.proctorlab.runner;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunCode;

/**
 * The shared pool. There is one consumer thread per slot ({@code proctorlab.runner.pool.slots}), and
 * each takes one run at a time (prefetch 1), so at most that many sandboxes run at once; the other
 * runs wait in the queue, in order, and cost nothing while they wait.
 */
@Component
class RunListener {

	private final SandboxRunner sandboxes;

	RunListener(SandboxRunner sandboxes) {
		this.sandboxes = sandboxes;
	}

	@RabbitListener(queues = Messaging.RUNS_QUEUE, concurrency = "${proctorlab.runner.pool.slots:4}")
	void on(RunCode command) {
		sandboxes.run(command);
	}

}
