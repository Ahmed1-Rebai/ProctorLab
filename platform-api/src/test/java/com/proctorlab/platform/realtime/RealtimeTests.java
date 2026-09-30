package com.proctorlab.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.proctorlab.platform.TestcontainersConfiguration;

/**
 * The live dashboard over a real WebSocket: the API runs on a random port, and people connect with
 * signed tokens (Keycloak's are replaced by tokens signed with a test key).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "management.health.mail.enabled=false", "proctorlab.proctoring.heartbeat-watch=false" })
@Import({ TestcontainersConfiguration.class, RealtimeTests.TestKeycloak.class })
class RealtimeTests {

	private static final SecretKeySpec KEY = new SecretKeySpec("realtime-tests-signing-key-of-at-least-32-bytes".getBytes(StandardCharsets.UTF_8), "HmacSHA256");

	/** Keycloak tokens, in these tests, are signed with a test key. */
	@TestConfiguration(proxyBeanMethods = false)
	static class TestKeycloak {

		@Bean
		@Primary
		JwtDecoder testKeycloakDecoder() {
			return NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build();
		}

	}

	@LocalServerPort
	int port;

	@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
	String issuer;

	@MockitoBean
	JavaMailSender mailSender;

	private RestClient http;

	private WebSocketStompClient stomp;

	private final List<StompSession> sessions = new java.util.ArrayList<>();

	private String school;

	private String teacher;

	private String sessionId;

	private String clientToken;

	private String attemptId;

	@BeforeEach
	void secureClientCandidateChecksIn() {
		http = RestClient.builder().baseUrl("http://localhost:" + port).build();
		stomp = new WebSocketStompClient(new StandardWebSocketClient());
		stomp.setMessageConverter(new JacksonJsonMessageConverter());
		school = "school-" + UUID.randomUUID().toString().substring(0, 8);
		teacher = token("teacher", school);
		String student = token("student", school);
		String examId = post(teacher, "/api/exams", Map.of("title", "Live", "durationMinutes", 30, "securityLevel", "SECURE_CLIENT")).get("id").toString();
		post(teacher, "/api/exams/" + examId + "/items", Map.of("points", 1, "content", Map.of("type", "MCQ", "prompt", "Pick A",
				"multipleAnswers", false, "options", List.of(Map.of("id", "a", "text", "A", "correct", true), Map.of("id", "b", "text", "B", "correct", false)))));
		Instant now = Instant.now();
		sessionId = post(teacher, "/api/exams/" + examId + "/sessions", Map.of("startsAt", now.minusSeconds(60).toString(),
				"endsAt", now.plus(Duration.ofHours(1)).toString())).get("id").toString();
		post(teacher, "/api/sessions/" + sessionId + "/candidates", Map.of("emails", List.of(email(student))));
		String code = get(teacher, "/api/sessions/" + sessionId).get("accessCode").toString();
		String ticket = post(student, "/api/sessions/" + sessionId + "/launch-ticket", Map.of()).get("ticket").toString();
		clientToken = post(null, "/api/client/tokens", Map.of("ticket", ticket)).get("token").toString();
		attemptId = post(clientToken, "/api/client/attempts", Map.of("accessCode", code, "systemCheck", Map.of("clientVersion", "0.1.0",
				"os", "Linux", "displays", 1, "blockedApps", List.of(), "virtualMachine", false, "virtualCamera", false,
				"camera", true, "microphone", true))).get("id").toString();
	}

	@AfterEach
	void disconnect() {
		sessions.forEach(session -> {
			if (session.isConnected()) session.disconnect();
		});
	}

	@Test
	void theDashboardSeesAPhoneWithinASecond() throws Exception {
		BlockingQueue<Map<String, Object>> updates = subscribe(connect(teacher), "/topic/sessions/" + sessionId + "/monitor");
		Map<String, Object> monitoring = post(clientToken, "/api/attempts/" + attemptId + "/monitoring", Map.of());
		long sent = System.nanoTime();
		signedBatch(monitoring, 1, "{\"type\": \"PHONE_DETECTED\", \"at\": \"" + Instant.now() + "\", \"data\": {\"confidence\": 0.8}}");

		Map<String, Object> update = updates.poll(3, TimeUnit.SECONDS);
		assertThat(update).as("an update within 3 s").isNotNull();
		assertThat(Duration.ofNanos(System.nanoTime() - sent)).isLessThan(Duration.ofSeconds(1));
		@SuppressWarnings("unchecked")
		Map<String, Object> seat = (Map<String, Object>) update.get("seat");
		assertThat(seat).containsEntry("attemptId", attemptId).containsEntry("level", "HIGH");
		assertThat(update.get("alerts").toString()).contains("PHONE_DETECTED");
	}

	@Test
	void aWarningReachesTheCandidatesSecureClient() throws Exception {
		BlockingQueue<Map<String, Object>> messages = subscribe(connect(clientToken), "/user/queue/messages");
		post(teacher, "/api/attempts/" + attemptId + "/messages", Map.of("kind", "WARNING", "text", "Eyes on your screen, please."));
		Map<String, Object> message = messages.poll(3, TimeUnit.SECONDS);
		assertThat(message).isNotNull().containsEntry("kind", "WARNING").containsEntry("text", "Eyes on your screen, please.");
	}

	@Test
	void onlyTheSessionsStaffFollowItsDashboard() throws Exception {
		String outsider = token("teacher", "school-" + UUID.randomUUID().toString().substring(0, 8));
		BlockingQueue<Map<String, Object>> teachers = subscribe(connect(teacher), "/topic/sessions/" + sessionId + "/monitor");
		Map<String, Object> monitoring = post(clientToken, "/api/attempts/" + attemptId + "/monitoring", Map.of());
		int seq = 0;
		for (String who : List.of(outsider, clientToken, token("student", school))) {
			StompSession session = connect(who);
			BlockingQueue<Map<String, Object>> updates = subscribe(session, "/topic/sessions/" + sessionId + "/monitor");
			signedBatch(monitoring, ++seq, "{\"type\": \"FOCUS_LOST\", \"at\": \"" + Instant.now() + "\"}");
			assertThat(teachers.poll(3, TimeUnit.SECONDS)).as("the session's teacher gets the update").isNotNull();
			assertThat(updates.poll(500, TimeUnit.MILLISECONDS)).as("nobody else does").isNull();
			assertThat(session.isConnected()).as("the server closes a connection that subscribes where it may not").isFalse();
		}
		assertThat(connectFails(null)).isTrue();
		assertThat(connectFails("not-a-token")).isTrue();
	}

	// ── helpers ──────────────────────────────────────────────────────────

	private String token(String role, String institution) {
		String subject = role + "-" + UUID.randomUUID();
		JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject(subject).issuedAt(Instant.now())
			.expiresAt(Instant.now().plus(Duration.ofHours(1)))
			.claim("preferred_username", subject).claim("name", "Test " + role).claim("email", subject + "@proctorlab.test")
			.claim("institutions", List.of(institution)).claim("realm_access", Map.of("roles", List.of(role)))
			.build();
		return new NimbusJwtEncoder(new ImmutableSecret<>(KEY)).encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
	}

	private static String email(String token) {
		String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
		return payload.replaceAll(".*\"email\":\"([^\"]+)\".*", "$1");
	}

	private StompSession connect(String token) throws Exception {
		StompHeaders headers = new StompHeaders();
		if (token != null) headers.add("Authorization", "Bearer " + token);
		StompSession session = stomp.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), headers,
				new StompSessionHandlerAdapter() {
				}).get(5, TimeUnit.SECONDS);
		sessions.add(session);
		return session;
	}

	private boolean connectFails(String token) {
		try {
			StompSession session = connect(token);
			Thread.sleep(300);
			return !session.isConnected();
		}
		catch (Exception e) {
			return true;
		}
	}

	private BlockingQueue<Map<String, Object>> subscribe(StompSession session, String destination) throws InterruptedException {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe(destination, new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			@SuppressWarnings("unchecked")
			public void handleFrame(StompHeaders headers, Object payload) {
				received.add((Map<String, Object>) payload);
			}
		});
		Thread.sleep(200); // the subscription reaches the broker
		return received;
	}

	private void signedBatch(Map<String, Object> monitoring, int seq, String event) throws Exception {
		byte[] body = "{\"epoch\": %s, \"seq\": %d, \"sentAt\": \"%s\", \"events\": [%s]}".formatted(monitoring.get("epoch"), seq, Instant.now(), event)
			.getBytes(StandardCharsets.UTF_8);
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(Base64.getDecoder().decode(monitoring.get("key").toString()), "HmacSHA256"));
		http.post().uri("/api/attempts/" + attemptId + "/events").header("Authorization", "Bearer " + clientToken)
			.header("X-ProctorLab-Signature", "sha256=" + HexFormat.of().formatHex(mac.doFinal(body)))
			.contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> post(String token, String path, Object body) {
		var request = http.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body);
		if (token != null) request.header("Authorization", "Bearer " + token);
		Map<String, Object> response = request.retrieve().body(Map.class);
		return response == null ? Map.of() : response;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> get(String token, String path) {
		return http.get().uri(path).header("Authorization", "Bearer " + token).retrieve().body(Map.class);
	}

}
