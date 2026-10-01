package com.proctorlab.platform.workspace;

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
 * Deletes the archives of candidates' workspaces once they are older than their retention period (180
 * days by default: they are needed to grade again). The grades and test results stay; the files do not.
 */
@Component
class ArchivePurge {

	private static final Logger log = LoggerFactory.getLogger(ArchivePurge.class);

	private static final int BATCH = 200;

	private final JdbcClient jdbc;

	private final ObjectStorage storage;

	private final StorageProperties properties;

	private final Clock clock;

	private final Counter purged;

	ArchivePurge(JdbcClient jdbc, ObjectStorage storage, StorageProperties properties, Clock clock, MeterRegistry meters) {
		this.jdbc = jdbc;
		this.storage = storage;
		this.properties = properties;
		this.clock = clock;
		this.purged = Counter.builder("proctorlab.retention.purged").description("Objects deleted after their retention period")
			.tag("kind", "workspace-archive").register(meters);
	}

	@Scheduled(fixedDelayString = "${proctorlab.storage.purge-interval:1h}", initialDelayString = "${proctorlab.storage.purge-initial-delay:2m}")
	@Transactional
	public int purge() {
		Instant cutoff = clock.instant().minus(properties.archiveRetention());
		List<UUID> old = jdbc.sql("""
				select id from workspaces
				where snapshot_key is not null and status in ('FROZEN', 'FAILED', 'REMOVED') and coalesce(frozen_at, created_at) < :cutoff
				order by created_at limit :batch
				""")
			.param("cutoff", Timestamp.from(cutoff)).param("batch", BATCH).query(UUID.class).list();
		List<UUID> deleted = new ArrayList<>();
		for (UUID workspace : old) {
			try {
				storage.delete(WorkspaceJobs.latestKey(workspace));
				storage.delete(WorkspaceJobs.finalKey(workspace));
				deleted.add(workspace);
			}
			catch (SdkException e) {
				log.warn("The archives of workspace {} could not be deleted: {}; they stay for the next run", workspace, e.getMessage());
			}
		}
		if (!deleted.isEmpty()) {
			jdbc.sql("update workspaces set snapshot_key = null, snapshot_bytes = null where id in (:ids)").param("ids", deleted).update();
			purged.increment(deleted.size());
			log.info("Deleted the archives of {} workspaces older than {}", deleted.size(), properties.archiveRetention());
		}
		return deleted.size();
	}

}
