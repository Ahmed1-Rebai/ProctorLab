package com.proctorlab.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * The two gateways. The public one forwards the API and hands workspaces to the workspace gateway untouched; the
 * workspace gateway, the only one a candidate's editor can reach, has no API route and no status page.
 */
class GatewayRolesTests {

	private static final String SECRET = "ZGV2ZWxvcG1lbnQtb25seS13b3Jrc3BhY2Utc2VjcmV0LWNoYW5nZS1tZS1pbi1wcm9kdWN0aW9u";

	/** What the stubs received: "name METHOD uri | host=… auth=…". */
	private static final List<String> received = new CopyOnWriteArrayList<>();

	private static HttpServer stub(String name) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			var headers = exchange.getRequestHeaders();
			received.add(name + " " + exchange.getRequestMethod() + " " + exchange.getRequestURI() + " | host=" + headers.getFirst("Host")
					+ " auth=" + (headers.getFirst("Authorization") == null ? "none" : "yes"));
			byte[] body = name.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		return server;
	}

	private static String token(String workspaceId) throws Exception {
		JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("proctorlab-workspace").subject("student").claim("typ", "workspace").claim("wid", workspaceId)
			.issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(60))).build();
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
		jwt.sign(new MACSigner(Base64.getDecoder().decode(SECRET)));
		return jwt.serialize();
	}

	/** The workspace gateway: profile "workspaces". Its upstream (the workspace) is a stub. */
	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
	@ActiveProfiles("workspaces")
	class WorkspaceGateway {

		private static HttpServer workspace;

		@LocalServerPort
		int port;

		@BeforeAll
		static void start() throws IOException {
			workspace = stub("workspace");
		}

		@AfterAll
		static void stop() {
			workspace.stop(0);
		}

		@DynamicPropertySource
		static void upstream(DynamicPropertyRegistry registry) throws IOException {
			if (workspace == null) {
				start();
			}
			registry.add("proctorlab.workspaces.upstream", () -> "http://127.0.0.1:" + workspace.getAddress().getPort());
		}

		@BeforeEach
		void clear() {
			received.clear();
		}

		@Test
		void servesWorkspacesAndNothingElse() throws Exception {
			WebTestClient client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
			String wid = UUID.randomUUID().toString();
			client.get().uri("/workspaces/{wid}/", wid).header(HttpHeaders.AUTHORIZATION, "Bearer " + token(wid)).exchange()
				.expectStatus().isOk().expectBody(String.class).isEqualTo("workspace");
			// No API, no documentation, no status page: a candidate's editor finds nothing else here.
			for (String path : List.of("/api/me", "/api/exams", "/ws/info", "/v3/api-docs", "/swagger-ui.html", "/actuator/health", "/actuator/prometheus", "/")) {
				client.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token(wid)).exchange().expectStatus().isNotFound();
			}
			client.post().uri("/api/client/tokens").exchange().expectStatus().isNotFound();
			assertThat(received).hasSize(1);
		}

	}

	/** The public gateway with a workspace gateway to hand workspaces to (a stub); its API is a stub too. */
	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
	class PublicGateway {

		private static HttpServer api;

		private static HttpServer workspaceGateway;

		@LocalServerPort
		int port;

		@BeforeAll
		static void start() throws IOException {
			api = stub("api");
			workspaceGateway = stub("workspace-gateway");
		}

		@AfterAll
		static void stop() {
			api.stop(0);
			workspaceGateway.stop(0);
		}

		@DynamicPropertySource
		static void upstreams(DynamicPropertyRegistry registry) throws IOException {
			if (api == null) {
				start();
			}
			registry.add("proctorlab.gateway.api-url", () -> "http://127.0.0.1:" + api.getAddress().getPort());
			registry.add("proctorlab.workspaces.gateway-url", () -> "http://127.0.0.1:" + workspaceGateway.getAddress().getPort());
		}

		@BeforeEach
		void clear() {
			received.clear();
		}

		@Test
		void forwardsTheApiAndHandsWorkspacesOverUntouched() {
			WebTestClient client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
			client.get().uri("/api/me").exchange().expectStatus().isOk().expectBody(String.class).isEqualTo("api");
			// The token is checked by the workspace gateway, not here: whatever comes is passed on, with its headers and Host.
			String wid = UUID.randomUUID().toString();
			client.get().uri("/workspaces/{wid}/static/a.js?x=1", wid).header(HttpHeaders.AUTHORIZATION, "Bearer anything").header(HttpHeaders.HOST, "exam.example.org")
				.exchange().expectStatus().isOk().expectBody(String.class).isEqualTo("workspace-gateway");
			assertThat(received).containsExactly("api GET /api/me | host=127.0.0.1:" + api.getAddress().getPort() + " auth=none",
					"workspace-gateway GET /workspaces/" + wid + "/static/a.js?x=1 | host=exam.example.org auth=yes");
		}

	}

}
