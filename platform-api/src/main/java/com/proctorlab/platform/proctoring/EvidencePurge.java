package com.proctorlab.platform.proctoring;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import software.amazon.awssdk.core.exception.SdkException;

import com.proctorlab.platform.storage.ObjectStorage;
import com.proctorlab.platform.storage.StorageProperties;

/**
 * Deletes the photos (events and check-ins) once they are older than the retention period (30 days by
 * default): the object first, then its record, so that a photo is never kept without being known. What
 * was deleted simply has no photo any more: events and check-ins keep their other data. The storage has
 * a lifecycle rule for the same period as a second line, in case this job did not run. It serves every
 * institution, so it reads the table directly.
 */
@Component
class EvidencePurge {

	private static final Logger log = LoggerFactory.getLogger(EvidencePurge.class);

	/** A bounded batch, so one run never holds a transaction open for long. */
	private static final int BATCH = 500;

	private final JdbcClient jdbc;

	private final ObjectStorage storage;

	private final StorageProperties properties;

	private final Clock clock;

	private final Counter purged;

	EvidencePurge(JdbcClient jdbc, ObjectStorage storage, StorageProperties properties, Clock clock, MeterRegistry meters) {
		this.jdbc = jdbc;
		this.storage = storage;
		this.properties = properties;
		this.clock = clock;
		this.purged = Counter.builder("proctorlab.retention.purged").description("Objects deleted after their retention period")
			.tag("kind", "evidence").register(meters);
	}

	@Scheduled(fixedDelayString = "${proctorlab.storage.purge-interval:1h}", initialDelayString = "${proctorlab.storage.purge-initial-delay:2m}")
	@Transactional
	public int purge() {
		Instant cutoff = clock.instant().minus(properties.evidenceRetention());
		record Old(UUID id, String key) {
		}
		List<Old> old = jdbc.sql("select id, object_key from evidence where created_at < :cutoff order by created_at limit :batch")
			.param("cutoff", Timestamp.from(cutoff)).param("batch", BATCH).query((rs, n) -> new Old(rs.getObject(1, UUID.class), rs.getString(2))).list();
		List<UUID> deleted = new ArrayList<>();
		for (Old photo : old) {
			try {
				storage.delete(photo.key());
				deleted.add(photo.id());
			}
			catch (SdkException e) {
				log.warn("Photo {} could not be deleted (the storage is unreachable?): {}; it stays for the next run", photo.key(), e.getMessage());
			}
		}
		if (!deleted.isEmpty()) {
			// The events and check-ins that showed them keep their data and lose the photo (on delete set null).
			jdbc.sql("delete from evidence where id in (:ids)").param("ids", deleted).update();
			purged.increment(deleted.size());
			log.info("Deleted {} photos older than {}", deleted.size(), properties.evidenceRetention());
		}
		return deleted.size();
	}

}
