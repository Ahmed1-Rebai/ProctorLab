package com.proctorlab.platform.common;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * One gauge per status, for Prometheus ("how many workspaces are READY"): a single grouped query
 * answers all of them, and its result is kept for a few seconds, so a scrape costs one query at most.
 */
public final class StatusGauges {

	private static final long KEEP_NANOS = TimeUnit.SECONDS.toNanos(5);

	private record Counts(Map<String, Integer> byStatus, long at) {
	}

	private StatusGauges() {
	}

	/** {@code sql} returns (status, count) rows; each of {@code statuses} gets a gauge named {@code name}, tagged status=…. */
	public static void register(MeterRegistry registry, String name, String description, JdbcClient jdbc, String sql, Collection<String> statuses) {
		AtomicReference<Counts> cache = new AtomicReference<>(new Counts(Map.of(), System.nanoTime() - 2 * KEEP_NANOS));
		for (String status : statuses) {
			Gauge.builder(name, () -> {
				Counts counts = cache.get();
				if (System.nanoTime() - counts.at() > KEEP_NANOS) {
					Map<String, Integer> fresh = new HashMap<>();
					try {
						jdbc.sql(sql).query((rs, n) -> fresh.put(rs.getString(1), rs.getInt(2))).list();
					}
					catch (RuntimeException e) {
						fresh.putAll(counts.byStatus()); // the database is busy or down: keep what was known
					}
					counts = new Counts(fresh, System.nanoTime());
					cache.set(counts);
				}
				return counts.byStatus().getOrDefault(status, 0);
			}).description(description).tag("status", status).register(registry);
		}
	}

}
