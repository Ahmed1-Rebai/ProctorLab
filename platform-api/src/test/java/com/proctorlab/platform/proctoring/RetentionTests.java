package com.proctorlab.platform.proctoring;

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

/**
 * Photos are deleted after the retention period (30 days), the object and its record, by the purge job: the
 * events and check-ins that showed them keep their data and lose the photo. Younger photos are left alone.
 */
class RetentionTests extends ApiTestSupport {

	@Autowired
	EvidencePurge purge;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	S3Client s3;

	@Value("${proctorlab.storage.bucket}")
	String bucket;

	@Test
	void photosOlderThanTheRetentionPeriodAreDeletedWithTheirRecords() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		Person student = person(school, "student");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		String sessionId = scheduleSession(teacher, examId, clock.instant().minus(Duration.ofMinutes(1)), clock.instant().plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		UUID attempt = UUID.fromString(idOf(mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId)))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()));

		Instant now = clock.instant();
		UUID oldEvent = photo(school, attempt, "EVENT", now.minus(Duration.ofDays(31)));
		UUID oldSelfie = photo(school, attempt, "SELFIE", now.minus(Duration.ofDays(45)));
		UUID oldId = photo(school, attempt, "ID_CARD", now.minus(Duration.ofDays(45)));
		UUID recent = photo(school, attempt, "EVENT", now.minus(Duration.ofDays(29)));
		UUID oldEventRow = eventShowing(school, attempt, oldEvent);
		UUID recentEventRow = eventShowing(school, attempt, recent);
		jdbc.sql("""
				insert into checkins (attempt_id, institution_id, status, consent_version, consented_at, selfie_evidence_id, id_evidence_id, calibration, submitted_at)
				values (:attempt, :institution, 'APPROVED', '1', :now, :selfie, :id, '{}'::jsonb, :now)
				""")
			.param("attempt", attempt).param("institution", school).param("now", Timestamp.from(now)).param("selfie", oldSelfie).param("id", oldId).update();

		assertThat(purge.purge()).isEqualTo(3);

		assertThat(exists(oldEvent)).isFalse();
		assertThat(exists(oldSelfie)).isFalse();
		assertThat(exists(oldId)).isFalse();
		assertThat(exists(recent)).as("29 days old: kept").isTrue();
		assertThat(objectExists(key(school, attempt, oldEvent))).isFalse();
		assertThat(objectExists(key(school, attempt, oldSelfie))).isFalse();
		assertThat(objectExists(key(school, attempt, recent))).isTrue();
		// The event keeps its data, without the photo; the check-in keeps its status.
		assertThat(jdbc.sql("select evidence_id from proctoring_events where id = :id").param("id", oldEventRow).query((rs, n) -> rs.getObject(1)).list().get(0)).isNull();
		assertThat(jdbc.sql("select evidence_id from proctoring_events where id = :id").param("id", recentEventRow).query((rs, n) -> rs.getObject(1, UUID.class)).single()).isEqualTo(recent);
		assertThat(jdbc.sql("select status || ':' || coalesce(selfie_evidence_id::text, 'none') from checkins where attempt_id = :id").param("id", attempt).query(String.class).single())
			.isEqualTo("APPROVED:none");
		assertThat(purge.purge()).as("nothing left to delete").isZero();

		// A month later the recent one is old too.
		clock.advance(Duration.ofDays(2));
		assertThat(purge.purge()).isEqualTo(1);
		assertThat(objectExists(key(school, attempt, recent))).isFalse();
	}

	private String key(String school, UUID attempt, UUID evidence) {
		return "evidence/" + school + "/" + attempt + "/" + evidence + ".jpg";
	}

	private UUID photo(String school, UUID attempt, String purpose, Instant createdAt) {
		UUID id = UUID.randomUUID();
		String key = key(school, attempt, id);
		s3.putObject(request -> request.bucket(bucket).key(key), RequestBody.fromBytes(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3 }));
		jdbc.sql("""
				insert into evidence (id, institution_id, attempt_id, object_key, content_type, size_bytes, created_at, purpose)
				values (:id, :institution, :attempt, :key, 'image/jpeg', 6, :at, :purpose)
				""")
			.param("id", id).param("institution", school).param("attempt", attempt).param("key", key).param("at", Timestamp.from(createdAt)).param("purpose", purpose).update();
		return id;
	}

	private UUID eventShowing(String school, UUID attempt, UUID evidence) {
		UUID id = UUID.randomUUID();
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				insert into proctoring_events (id, institution_id, attempt_id, type, severity, source, occurred_at, received_at, data, evidence_id)
				values (:id, :institution, :attempt, 'PHONE_DETECTED', 'HIGH', 'CLIENT', :now, :now, '{}'::jsonb, :evidence)
				""")
			.param("id", id).param("institution", school).param("attempt", attempt).param("now", now).param("evidence", evidence).update();
		return id;
	}

	private boolean exists(UUID evidence) {
		return jdbc.sql("select count(*) from evidence where id = :id").param("id", evidence).query(Integer.class).single() == 1;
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
