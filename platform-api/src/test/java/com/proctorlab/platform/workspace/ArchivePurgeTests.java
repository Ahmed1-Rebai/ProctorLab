package com.proctorlab.platform.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.proctorlab.platform.ApiTestSupport;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** The archives of candidates' workspaces are kept for the archive retention period (180 days), then deleted. */
class ArchivePurgeTests extends ApiTestSupport {

	@Autowired
	ArchivePurge purge;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	S3Client s3;

	@Value("${proctorlab.storage.bucket}")
	String bucket;

	@Test
	void oldArchivesAreDeletedAndTheRecentOnesKept() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		String envId = idOf(mvc.perform(post("/api/environments").with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\": \"Java\", \"template\": \"JAVA_MAVEN\", \"files\": {}}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		Instant now = clock.instant();
		UUID old = frozenWorkspace(school, envId, now.minus(Duration.ofDays(181)));
		UUID recent = frozenWorkspace(school, envId, now.minus(Duration.ofDays(30)));

		assertThat(purge.purge()).isGreaterThanOrEqualTo(1);

		assertThat(objectExists(WorkspaceJobs.finalKey(old))).isFalse();
		assertThat(objectExists(WorkspaceJobs.latestKey(old))).isFalse();
		assertThat(snapshotKey(old)).isNull();
		assertThat(objectExists(WorkspaceJobs.finalKey(recent))).isTrue();
		assertThat(snapshotKey(recent)).isEqualTo(WorkspaceJobs.finalKey(recent));
		assertThat(purge.purge()).as("only once").isZero();
	}

	private UUID frozenWorkspace(String school, String environment, Instant frozenAt) {
		UUID id = UUID.randomUUID();
		s3.putObject(request -> request.bucket(bucket).key(WorkspaceJobs.finalKey(id)), RequestBody.fromBytes(new byte[] { 1, 2, 3 }));
		s3.putObject(request -> request.bucket(bucket).key(WorkspaceJobs.latestKey(id)), RequestBody.fromBytes(new byte[] { 1, 2 }));
		jdbc.sql("""
				insert into workspaces (id, institution_id, environment_id, image, status, created_at, frozen_at, snapshot_key, snapshot_bytes, attempt_id)
				values (:id, :institution, :environment, 'localhost:5000/x:1', 'REMOVED', :at, :at, :key, 3, null)
				""")
			.param("id", id).param("institution", school).param("environment", UUID.fromString(environment)).param("at", Timestamp.from(frozenAt))
			.param("key", WorkspaceJobs.finalKey(id)).update();
		return id;
	}

	private String snapshotKey(UUID workspace) {
		return jdbc.sql("select snapshot_key from workspaces where id = :id").param("id", workspace).query((rs, n) -> rs.getString(1)).list().get(0);
	}

	private boolean objectExists(String key) {
		try {
			s3.headObject(request -> request.bucket(bucket).key(key));
			return true;
		}
		catch (NoSuchKeyException e) {
			return false;
		}
	}

}
