package com.proctorlab.runner;

import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.proctorlab.contracts.GradeCode;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunCode;

/**
 * The shared pool. There is one consumer thread per slot ({@code proctorlab.runner.pool.slots}), and
 * each takes one command at a time (prefetch 1), so at most that many sandboxes run at once; the other
 * commands wait in the queue, in order, and cost nothing while they wait. The candidates' runs and the
 * grading of finished exams use the same slots.
 */
@Component
@RabbitListener(queues = Messaging.RUNS_QUEUE, concurrency = "${proctorlab.runner.pool.slots:4}")
class RunListener {

	private final SandboxRunner sandboxes;

	private final GradeRunner grades;

	RunListener(SandboxRunner sandboxes, GradeRunner grades) {
		this.sandboxes = sandboxes;
		this.grades = grades;
	}

	@RabbitHandler
	void on(RunCode command) {
		sandboxes.run(command);
	}

	@RabbitHandler
	void on(GradeCode command) {
		grades.grade(command);
	}

}
