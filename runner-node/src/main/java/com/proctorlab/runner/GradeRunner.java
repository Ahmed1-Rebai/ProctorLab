package com.proctorlab.runner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;

import com.proctorlab.contracts.GradeCode;
import com.proctorlab.contracts.GradeFinished;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.TestResult;

/**
 * Grades with the teacher's hidden tests, in a sandbox of the shared pool (the caller holds a slot).
 * The sandbox gets the candidate's files, the solution and the hidden tests, and runs the image's
 * {@code grade.sh}, which runs the hidden tests and prints their JUnit reports; this parses them.
 */
@Service
class GradeRunner {

	/** Reports and the log around them can be long: more room than a candidate's run gets. */
	private static final long OUTPUT_LIMIT = DataSize.ofMegabytes(2).toBytes();

	private static final int LOG_TAIL = 16 * 1024;

	private static final Logger log = LoggerFactory.getLogger(GradeRunner.class);

	private final SandboxRunner sandboxes;

	private final ObjectStore store;

	private final RabbitTemplate rabbit;

	private final RunnerProperties properties;

	private final MeterRegistry meters;

	GradeRunner(SandboxRunner sandboxes, ObjectStore store, RabbitTemplate rabbit, RunnerProperties properties, MeterRegistry meters) {
		this.sandboxes = sandboxes;
		this.store = store;
		this.rabbit = rabbit;
		this.properties = properties;
		this.meters = meters;
	}

	void grade(GradeCode command) {
		GradeFinished finished = run(command);
		report(finished);
		meters.counter("proctorlab.runner.grades", "outcome", finished.outcome().name()).increment();
	}

	/** Grades and returns the result (nothing is sent). */
	GradeFinished run(GradeCode command) {
		Path archive = null;
		Path input = null;
		try {
			if (command.archiveKey() != null) {
				archive = store.download(command.archiveKey());
			}
			input = GradeInputs.build(archive, command.solution(), command.hiddenTests(), properties.pool().maxInput().toBytes());
			var result = sandboxes.execute(new SandboxRunner.Spec(command.image(), "grade-" + command.gradeId(), input,
					command.fromStarter() ? "cp -a /opt/proctorlab/baseline/. /home/coder/workspace/" : "true", "/opt/proctorlab/grade.sh",
					Map.of("HIDDEN_TESTS", String.join(" ", command.hiddenTests().keySet())), command.timeoutSeconds(), OUTPUT_LIMIT));
			JunitReports.Printed printed = JunitReports.split(result.output());
			List<TestResult> tests = JunitReports.parse(printed.reports());
			String text = printed.log().strip();
			String tail = text.length() > LOG_TAIL ? "…" + text.substring(text.length() - LOG_TAIL) : text;
			log.info("Grade {}: {} ({} tests read)", command.gradeId(), result.outcome(), tests.size());
			return new GradeFinished(command.gradeId(), command.institutionId(), result.outcome(), tests, tail, Instant.now(), result.error());
		}
		catch (Exception e) {
			String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage().strip().lines().findFirst().orElse("");
			log.warn("Grade {} could not run: {}", command.gradeId(), message);
			return new GradeFinished(command.gradeId(), command.institutionId(), Outcome.ERROR, List.of(), "", Instant.now(), message);
		}
		finally {
			delete(archive);
			delete(input);
		}
	}

	private void report(GradeFinished event) {
		rabbit.convertAndSend(Messaging.EVENTS, event.route(), event);
	}

	private static void delete(Path file) {
		if (file != null) {
			try {
				Files.deleteIfExists(file);
			}
			catch (IOException ignored) {
				// a temporary file
			}
		}
	}

}
