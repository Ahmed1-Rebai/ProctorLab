package com.proctorlab.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

import com.jayway.jsonpath.JsonPath;

/** Steps of a Secure Client exam, for tests: launch, monitoring, photos, check-in and its approval. */
public abstract class SecureClientTestSupport extends ApiTestSupport {

	/** A system check that passes. */
	protected static final String READY = """
			{"clientVersion": "0.1.0", "os": "Linux 6.14", "displays": 1, "blockedApps": [],
			 "virtualMachine": false, "virtualCamera": false, "camera": true, "microphone": true}
			""";

	/** Centre and corners, with the head turned a little towards each. */
	protected static final String CALIBRATION = """
			{"points": [
			  {"target": "CENTER", "yaw": 0, "pitch": 0, "eyeX": 0, "eyeY": 0},
			  {"target": "TOP_LEFT", "yaw": -12, "pitch": 8, "eyeX": -0.3, "eyeY": 0.2},
			  {"target": "TOP_RIGHT", "yaw": 12, "pitch": 8, "eyeX": 0.3, "eyeY": 0.2},
			  {"target": "BOTTOM_LEFT", "yaw": -12, "pitch": -8, "eyeX": -0.3, "eyeY": -0.2},
			  {"target": "BOTTOM_RIGHT", "yaw": 12, "pitch": -8, "eyeX": 0.3, "eyeY": -0.2}]}
			""";

	protected final HttpClient http = HttpClient.newHttpClient();

	@Autowired
	protected S3Client s3;

	/** The Secure Client's token, from a launch link for this session. */
	protected String clientToken(Person student, String sessionId) throws Exception {
		String ticket = JsonPath.read(mvc.perform(post("/api/sessions/{id}/launch-ticket", sessionId).with(student.token()))
			.andReturn().getResponse().getContentAsString(), "$.ticket");
		return JsonPath.read(mvc.perform(post("/api/client/tokens").contentType(MediaType.APPLICATION_JSON)
				.content("{\"ticket\": \"%s\"}".formatted(ticket)))
			.andReturn().getResponse().getContentAsString(), "$.token");
	}

	/** Starts the attempt in the Secure Client (it then waits for its check-in). */
	protected String startInSecureClient(String token, String accessCode) throws Exception {
		return JsonPath.read(asClient(token, post("/api/client/attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"accessCode\": \"%s\", \"systemCheck\": %s}".formatted(accessCode, READY)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	protected ResultActions asClient(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	protected ResultActions requestUpload(String token, String attemptId, long size, String purpose) throws Exception {
		waitForBucket();
		return asClient(token, post("/api/attempts/{id}/evidence-uploads", attemptId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"contentType\": \"image/jpeg\", \"size\": %d, \"purpose\": %s}".formatted(size,
					purpose == null ? "null" : "\"" + purpose + "\"")));
	}

	/** Uploads a photo straight to the storage, as the Secure Client does, and returns its evidence id. */
	protected String uploadPhoto(String token, String attemptId, String purpose) throws Exception {
		byte[] photo = fakeJpeg(1500);
		String upload = requestUpload(token, attemptId, photo.length, purpose).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		assertThat(putToStorage(JsonPath.read(upload, "$.uploadUrl"), "image/jpeg", photo)).isEqualTo(200);
		return JsonPath.read(upload, "$.evidenceId");
	}

	/** Monitoring (needed for photos), a selfie, an ID photo and the calibration. */
	protected ResultActions submitCheckIn(String token, String attemptId) throws Exception {
		asClient(token, post("/api/attempts/{id}/monitoring", attemptId)).andExpect(status().isOk());
		String selfie = uploadPhoto(token, attemptId, "SELFIE");
		String idCard = uploadPhoto(token, attemptId, "ID_CARD");
		return asClient(token, put("/api/attempts/{id}/checkin", attemptId).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"consentVersion": "2026-11", "selfieEvidenceId": "%s", "idCardEvidenceId": "%s", "calibration": %s}
					""".formatted(selfie, idCard, CALIBRATION)));
	}

	/** The full check-in, approved by the teacher: the exam time starts. */
	protected void checkInApproved(Person teacher, String token, String attemptId) throws Exception {
		submitCheckIn(token, attemptId).andExpect(status().isOk());
		mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(teacher.token())).andExpect(status().isOk());
	}

	/** A monitoring epoch and its batch-signing key. */
	protected record Monitoring(int epoch, String key) {
	}

	protected Monitoring startMonitoring(String token, String attemptId) throws Exception {
		String body = asClient(token, post("/api/attempts/{id}/monitoring", attemptId)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return new Monitoring(JsonPath.read(body, "$.epoch"), JsonPath.read(body, "$.key"));
	}

	/** A signed batch, as the Secure Client sends it. */
	protected ResultActions sendBatch(String token, String attemptId, Monitoring monitoring, long seq, String events) throws Exception {
		byte[] body = """
				{"epoch": %d, "seq": %d, "sentAt": "%s", "events": [%s]}""".formatted(monitoring.epoch(), seq, clock.instant(), events)
			.getBytes(java.nio.charset.StandardCharsets.UTF_8);
		javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
		mac.init(new javax.crypto.spec.SecretKeySpec(java.util.Base64.getDecoder().decode(monitoring.key()), "HmacSHA256"));
		return asClient(token, post("/api/attempts/{id}/events", attemptId).contentType(MediaType.APPLICATION_JSON).content(body)
			.header("X-ProctorLab-Signature", "sha256=" + java.util.HexFormat.of().formatHex(mac.doFinal(body))));
	}

	protected int putToStorage(String url, String contentType, byte[] body) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", contentType)
			.PUT(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
	}

	protected byte[] download(String url) throws Exception {
		HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
		assertThat(response.statusCode()).isEqualTo(200);
		return response.body();
	}

	/** The bucket is created in the background at startup. */
	protected void waitForBucket() throws InterruptedException {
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
	protected static byte[] fakeJpeg(int size) {
		byte[] bytes = new byte[size];
		Arrays.fill(bytes, (byte) 0x42);
		bytes[0] = (byte) 0xFF;
		bytes[1] = (byte) 0xD8;
		bytes[size - 2] = (byte) 0xFF;
		bytes[size - 1] = (byte) 0xD9;
		return bytes;
	}

}
