package com.proctorlab.platform.proctoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.ApiTestSupport;

class ProctoringApiTests extends ApiTestSupport {

	private static final String READY = """
			{"clientVersion": "0.1.0", "os": "Linux 6.14", "displays": 1, "blockedApps": [],
			 "virtualMachine": false, "virtualCamera": false, "camera": true, "microphone": true}
			""";

	@Autowired
	HeartbeatWatch heartbeatWatch;

	private String school;

	private Person teacher;

	private Person student;

	private String sessionId;

	private String token;

	private String attemptId;

	/** A Secure Client exam, started by the student in the Secure Client. */
	@BeforeEach
	void runningSecureClientAttempt() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		String examId = createExam(teacher, 30, "SECURE_CLIENT");
		addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();
		sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		String ticket = JsonPath.read(mvc.perform(post("/api/sessions/{id}/launch-ticket", sessionId).with(student.token()))
			.andReturn().getResponse().getContentAsString(), "$.ticket");
		token = JsonPath.read(mvc.perform(post("/api/client/tokens").contentType(MediaType.APPLICATION_JSON)
				.content("{\"ticket\": \"%s\"}".formatted(ticket)))
			.andReturn().getResponse().getContentAsString(), "$.token");
		attemptId = JsonPath.read(asClient(post("/api/client/attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"accessCode\": \"%s\", \"systemCheck\": %s}".formatted(accessCode(teacher, sessionId), READY)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	@Test
	void signedBatchesAreStoredWithTheServersSeverity() throws Exception {
		Monitoring monitoring = startMonitoring();
		assertThat(monitoring.epoch()).isEqualTo(1);
		send(monitoring, 1, """
				{"type": "DISPLAY_ADDED", "at": "%s", "data": {"displays": 2}},
				{"type": "PROHIBITED_PROCESS", "at": "%s", "data": {"apps": ["discord"]}}
				""".formatted(clock.instant(), clock.instant()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.seq").value(1));

		events()
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].type").value("DISPLAY_ADDED"))
			.andExpect(jsonPath("$[0].severity").value("HIGH"))
			.andExpect(jsonPath("$[0].source").value("CLIENT"))
			.andExpect(jsonPath("$[0].batchSeq").value(1))
			.andExpect(jsonPath("$[0].data.displays").value(2))
			.andExpect(jsonPath("$[1].data.apps[0]").value("discord"));
	}

	@Test
	void aRetriedBatchIsStoredOnceAndAReplayIsRefused() throws Exception {
		Monitoring monitoring = startMonitoring();
		String focusLost = "{\"type\": \"FOCUS_LOST\", \"at\": \"%s\"}".formatted(clock.instant());
		byte[] first = batch(monitoring.epoch(), 1, focusLost);
		send(monitoring, first).andExpect(status().isAccepted());
		send(monitoring, first).andExpect(status().isAccepted()).andExpect(jsonPath("$.seq").value(1)); // the answer was lost: sent again
		send(monitoring, 2, "").andExpect(status().isAccepted());
		send(monitoring, first)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Batch already received"));
		events().andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void refusesBatchesThatAreNotSignedWithTheAttemptsKey() throws Exception {
		Monitoring monitoring = startMonitoring();
		byte[] body = batch(monitoring.epoch(), 1, "");
		postBatch(body, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.title").value("Invalid signature"));
		postBatch(body, "sha256=" + "00".repeat(32)).andExpect(status().isForbidden());
		byte[] otherKey = Base64.getDecoder().decode(startMonitoring().key());
		// The second start replaced the key; the first one no longer signs anything.
		postBatch(batch(2, 1, ""), signature(Base64.getDecoder().decode(monitoring.key()), batch(2, 1, "")))
			.andExpect(status().isForbidden());
		postBatch(batch(2, 1, ""), signature(otherKey, batch(2, 1, ""))).andExpect(status().isAccepted());
	}

	@Test
	void refusesMalformedBatchesAndEventsOnlyTheServerRecords() throws Exception {
		Monitoring monitoring = startMonitoring();
		send(monitoring, "not json".getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Invalid batch"));
		send(monitoring, 1, "{\"type\": \"HEARTBEAT_MISSED\", \"at\": \"%s\"}".formatted(clock.instant()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Only the server records HEARTBEAT_MISSED."));
		send(monitoring, 1, "{\"type\": \"MADE_UP\", \"at\": \"%s\"}".formatted(clock.instant()))
			.andExpect(status().isBadRequest());
		send(monitoring, 0, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail", containsString("seq")));
	}

	@Test
	void missingBatchesAreRecorded() throws Exception {
		Monitoring monitoring = startMonitoring();
		send(monitoring, 1, "").andExpect(status().isAccepted());
		send(monitoring, 4, "").andExpect(status().isAccepted());
		events()
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].type").value("SEQUENCE_GAP"))
			.andExpect(jsonPath("$[0].source").value("SERVER"))
			.andExpect(jsonPath("$[0].data.missingFrom").value(2))
			.andExpect(jsonPath("$[0].data.missingTo").value(3));
	}

	@Test
	void aSilentClientIsFlaggedOnceThenResumes() throws Exception {
		Monitoring monitoring = startMonitoring();
		send(monitoring, 1, "").andExpect(status().isAccepted());

		clock.advance(Duration.ofSeconds(20));
		heartbeatWatch.check();
		events().andExpect(jsonPath("$.length()").value(0)); // two heartbeats may be late: not yet

		clock.advance(Duration.ofSeconds(15));
		heartbeatWatch.check();
		heartbeatWatch.check();
		events()
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].type").value("HEARTBEAT_MISSED"))
			.andExpect(jsonPath("$[0].severity").value("HIGH"));

		send(monitoring, 2, "").andExpect(status().isAccepted());
		events()
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[1].type").value("HEARTBEAT_RESUMED"))
			.andExpect(jsonPath("$[1].data.silentSeconds").value(35));
	}

	@Test
	void aSecureClientThatNeverStartsMonitoringIsFlagged() throws Exception {
		clock.advance(Duration.ofSeconds(31));
		heartbeatWatch.check();
		events().andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].type").value("HEARTBEAT_MISSED"));

		// When it does start, the silence ends; this first start is not a restart.
		startMonitoring();
		events().andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[1].type").value("HEARTBEAT_RESUMED"));
	}

	@Test
	void restartingTheClientIsRecordedAndTheOldWindowIsTurnedAway() throws Exception {
		Monitoring first = startMonitoring();
		Monitoring second = startMonitoring();
		assertThat(second.epoch()).isEqualTo(2);
		send(first, 1, "").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Monitoring restarted"));
		send(second, 1, "").andExpect(status().isAccepted());
		events().andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].type").value("CLIENT_RESTARTED"))
			.andExpect(jsonPath("$[0].data.epoch").value(2));
	}

	@Test
	void monitoringEndsWithTheExam() throws Exception {
		Monitoring monitoring = startMonitoring();
		asClient(post("/api/attempts/{id}/submit", attemptId)).andExpect(status().isOk());
		send(monitoring, 1, "").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Already submitted"));

		clock.advance(Duration.ofMinutes(5));
		heartbeatWatch.check();
		events().andExpect(jsonPath("$.length()").value(0)); // a finished exam is never "silent"
	}

	@Test
	void onlyTheSecureClientReportsAndOnlyStaffRead() throws Exception {
		mvc.perform(post("/api/attempts/{id}/monitoring", attemptId).with(student.token()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.title").value("Secure Client only"));
		mvc.perform(get("/api/attempts/{id}/events", attemptId).with(student.token())).andExpect(status().isForbidden());
		asClient(get("/api/attempts/{id}/events", attemptId)).andExpect(status().isForbidden());
		mvc.perform(get("/api/attempts/{id}/events", attemptId).with(person(institution(), "teacher").token()))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/attempts/{id}/events", attemptId).with(person(school, "proctor").token()))
			.andExpect(status().isOk());
	}

	@Test
	void evidencePhotosGoStraightToStorageAndStaffCanViewThem() throws Exception {
		Monitoring monitoring = startMonitoring();
		byte[] photo = fakeJpeg(2048);
		String upload = requestUpload(photo.length).andExpect(status().isCreated())
			.andExpect(jsonPath("$.headers['Content-Type']").value("image/jpeg"))
			.andReturn().getResponse().getContentAsString();
		String evidenceId = JsonPath.read(upload, "$.evidenceId");
		assertThat(put(JsonPath.read(upload, "$.uploadUrl"), "image/jpeg", photo)).isEqualTo(200);

		send(monitoring, 1, """
				{"type": "PHONE_DETECTED", "at": "%s", "data": {"confidence": 0.82}, "evidenceId": "%s"}
				""".formatted(clock.instant(), evidenceId))
			.andExpect(status().isAccepted());

		String events = events()
			.andExpect(jsonPath("$[0].type").value("PHONE_DETECTED"))
			.andExpect(jsonPath("$[0].evidenceId").value(evidenceId))
			.andReturn().getResponse().getContentAsString();
		HttpResponse<byte[]> view = http.send(HttpRequest.newBuilder(URI.create(JsonPath.read(events, "$[0].evidenceUrl"))).build(),
				HttpResponse.BodyHandlers.ofByteArray());
		assertThat(view.statusCode()).isEqualTo(200);
		assertThat(view.body()).isEqualTo(photo);
	}

	@Test
	void anUploadLinkTakesOnlyTheAnnouncedPhoto() throws Exception {
		startMonitoring();
		byte[] photo = fakeJpeg(1000);
		String url = JsonPath.read(requestUpload(photo.length).andReturn().getResponse().getContentAsString(), "$.uploadUrl");
		assertThat(put(url, "image/jpeg", fakeJpeg(5000))).isEqualTo(403); // bigger than announced
		assertThat(put(url, "text/html", photo)).isEqualTo(403); // another type
		requestUpload(2 * 1024 * 1024).andExpect(status().isBadRequest()); // over 1 MiB
		asClient(post("/api/attempts/{id}/evidence-uploads", attemptId).contentType(MediaType.APPLICATION_JSON)
				.content("{\"contentType\": \"image/png\", \"size\": 100}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void eventsCanOnlyNameTheirAttemptsPhotos() throws Exception {
		Monitoring monitoring = startMonitoring();
		send(monitoring, 1, """
				{"type": "PHONE_DETECTED", "at": "%s", "evidenceId": "%s"}
				""".formatted(clock.instant(), java.util.UUID.randomUUID()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("A photo named in the batch was not uploaded for this attempt."));
	}

	// ── helpers ──────────────────────────────────────────────────────────

	private final HttpClient http = HttpClient.newHttpClient();

	@Autowired
	S3Client s3;

	private ResultActions requestUpload(long size) throws Exception {
		waitForBucket();
		return asClient(post("/api/attempts/{id}/evidence-uploads", attemptId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"contentType\": \"image/jpeg\", \"size\": %d}".formatted(size)));
	}

	private int put(String url, String contentType, byte[] body) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", contentType)
			.PUT(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
	}

	/** The bucket is created in the background at startup. */
	private void waitForBucket() throws InterruptedException {
		for (int i = 0; i < 50; i++) {
			try {
				s3.headBucket(request -> request.bucket("proctorlab"));
				return;
			}
			catch (NoSuchBucketException e) {
				Thread.sleep(200);
			}
		}
	}

	/** JPEG start and end markers around filler bytes: enough for storage, which does not decode it. */
	private static byte[] fakeJpeg(int size) {
		byte[] bytes = new byte[size];
		java.util.Arrays.fill(bytes, (byte) 0x42);
		bytes[0] = (byte) 0xFF;
		bytes[1] = (byte) 0xD8;
		bytes[size - 2] = (byte) 0xFF;
		bytes[size - 1] = (byte) 0xD9;
		return bytes;
	}

	private record Monitoring(int epoch, String key) {
	}

	private Monitoring startMonitoring() throws Exception {
		String body = asClient(post("/api/attempts/{id}/monitoring", attemptId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.checkSeconds").value(3))
			.andExpect(jsonPath("$.heartbeatSeconds").value(10))
			.andReturn().getResponse().getContentAsString();
		return new Monitoring(JsonPath.read(body, "$.epoch"), JsonPath.read(body, "$.key"));
	}

	private byte[] batch(int epoch, long seq, String events) {
		return """
				{"epoch": %d, "seq": %d, "sentAt": "%s", "events": [%s]}""".formatted(epoch, seq, clock.instant(), events)
			.getBytes(StandardCharsets.UTF_8);
	}

	private ResultActions send(Monitoring monitoring, long seq, String events) throws Exception {
		return send(monitoring, batch(monitoring.epoch(), seq, events));
	}

	private ResultActions send(Monitoring monitoring, byte[] body) throws Exception {
		return postBatch(body, signature(Base64.getDecoder().decode(monitoring.key()), body));
	}

	private ResultActions postBatch(byte[] body, String signature) throws Exception {
		var request = post("/api/attempts/{id}/events", attemptId).contentType(MediaType.APPLICATION_JSON).content(body);
		if (signature != null) {
			request.header(ProctoringApi.SIGNATURE_HEADER, signature);
		}
		return asClient(request);
	}

	private static String signature(byte[] key, byte[] body) {
		return "sha256=" + HexFormat.of().formatHex(EventKeys.hmac(key, body));
	}

	private ResultActions events() throws Exception {
		return mvc.perform(get("/api/attempts/{id}/events", attemptId).with(teacher.token()));
	}

	private ResultActions asClient(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

}
