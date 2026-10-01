package com.proctorlab.runner;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.amqp.rabbit.core.RabbitTemplate;

import com.proctorlab.contracts.BuildLog;
import com.proctorlab.contracts.EnvironmentBuilt;
import com.proctorlab.contracts.Messaging;

/** Sends a build's output to the API in batches (at most every second or 50 lines), then its result. */
final class BuildReporter {

	private static final int BATCH = 50;

	private static final long FLUSH_MS = 1000;

	private final RabbitTemplate rabbit;

	private final UUID buildId;

	private final String institutionId;

	private final List<String> pending = new ArrayList<>();

	private long lastFlush = System.currentTimeMillis();

	BuildReporter(RabbitTemplate rabbit, UUID buildId, String institutionId) {
		this.rabbit = rabbit;
		this.buildId = buildId;
		this.institutionId = institutionId;
	}

	synchronized void line(String line) {
		pending.add(line.length() > 2000 ? line.substring(0, 2000) + "…" : line);
		if (pending.size() >= BATCH || System.currentTimeMillis() - lastFlush >= FLUSH_MS) {
			flush();
		}
	}

	synchronized void flush() {
		if (!pending.isEmpty()) {
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new BuildLog(buildId, institutionId, List.copyOf(pending)));
			pending.clear();
		}
		lastFlush = System.currentTimeMillis();
	}

	void succeeded(String image, String digest, List<String> checks) {
		flush();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new EnvironmentBuilt(buildId, institutionId, true, image, digest, checks, null));
	}

	void failed(String error) {
		line("✗ " + error);
		flush();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new EnvironmentBuilt(buildId, institutionId, false, null, null, List.of(), error));
	}

}
