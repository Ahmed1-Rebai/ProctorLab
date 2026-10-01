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
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/** The workspace route, against a fake workspace (a plain HTTP server standing in for code-server). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WorkspaceGatewayTests {

	private static final String SECRET = "ZGV2ZWxvcG1lbnQtb25seS13b3Jrc3BhY2Utc2VjcmV0LWNoYW5nZS1tZS1pbi1wcm9kdWN0aW9u";

	private static HttpServer workspace;

	/** What the fake workspace received: "METHOD uri | header values". */
	private static final List<String> received = new CopyOnWriteArrayList<>();

	@LocalServerPort
	int port;

	private WebTestClient client;

	private final String wid = UUID.randomUUID().toString();

	@BeforeAll
	static void startWorkspace() throws IOException {
		workspace = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		workspace.createContext("/", exchange -> {
			var headers = exchange.getRequestHeaders();
			received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " | auth=" + headers.getFirst("Authorization")
					+ " | cookie=" + headers.getFirst("Cookie") + " | host=" + headers.getFirst("Host"));
			byte[] body = "code-server".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "text/plain");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		workspace.start();
	}

	@AfterAll
	static void stopWorkspace() {
		workspace.stop(0);
	}

	@DynamicPropertySource
	static void upstream(DynamicPropertyRegistry registry) throws IOException {
		if (workspace == null) {
			startWorkspace();
		}
		registry.add("proctorlab.workspaces.upstream", () -> "http://127.0.0.1:" + workspace.getAddress().getPort());
	}

	@BeforeEach
	void connect() {
		received.clear();
		client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
	}

	@Test
	void aWorkspaceNeedsItsToken() {
		for (String token : new String[] { null, "garbage", token(UUID.randomUUID().toString(), 60, JWSAlgorithm.HS256, SECRET),
				token(wid, -60, JWSAlgorithm.HS256, SECRET), token(wid, 60, JWSAlgorithm.HS256, "b3RoZXItc2VjcmV0LW90aGVyLXNlY3JldC1vdGhlci1zZWNyZXQh"),
				token(wid, 60, JWSAlgorithm.HS384, SECRET), token(wid, 60, JWSAlgorithm.HS256, SECRET, "other-issuer", "workspace"),
				token(wid, 60, JWSAlgorithm.HS256, SECRET, "proctorlab-workspace", "client") }) {
			WebTestClient.RequestHeadersSpec<?> request = client.get().uri("/workspaces/{wid}/", wid);
			if (token != null) {
				request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
			}
			request.exchange().expectStatus().isUnauthorized().expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
		}
		assertThat(received).as("nothing reached the workspace").isEmpty();
	}

	@Test
	void aTokenOpensItsWorkspaceAndTheCredentialsStayAtTheGateway() {
		client.get().uri(url("/workspaces/" + wid + "/static/app.js?folder=%2Fhome%2Fcoder&x=1"))
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(wid, 60, JWSAlgorithm.HS256, SECRET))
			.header(HttpHeaders.COOKIE, "theme=dark; pl_ws_" + wid.replace("-", "") + "=secret")
			.header("X-Forwarded-Host", "exam.example.org, edge:8000")
			.exchange().expectStatus().isOk().expectBody(String.class).isEqualTo("code-server");
		assertThat(received).singleElement().satisfies(request -> {
			assertThat(request).startsWith("GET /static/app.js?folder=%2Fhome%2Fcoder&x=1 |");
			assertThat(request).contains("auth=null").doesNotContain("secret").contains("cookie=theme=dark");
			assertThat(request).contains("host=exam.example.org").doesNotContain("host=localhost");
		});
	}

	@Test
	void theFirstVisitTradesTheTokenInTheUrlForACookie() {
		String token = token(wid, 600, JWSAlgorithm.HS256, SECRET);
		var redirect = client.get().uri(url("/workspaces/" + wid + "/?folder=%2Fhome&token=" + token))
			.exchange().expectStatus().isFound()
			.expectHeader().valueEquals(HttpHeaders.LOCATION, "/workspaces/" + wid + "/?folder=%2Fhome")
			.expectHeader().value(HttpHeaders.SET_COOKIE, cookie -> assertThat(cookie)
				.startsWith("pl_ws_" + wid.replace("-", "") + "=" + token).contains("Path=/workspaces/" + wid + "/")
				.containsIgnoringCase("HttpOnly").contains("SameSite=Lax").containsPattern("Max-Age=(5|6)\\d\\d"))
			.returnResult(String.class);
		assertThat(redirect).isNotNull();
		assertThat(received).isEmpty();

		client.get().uri(url("/workspaces/" + wid + "/?folder=%2Fhome"))
			.cookie("pl_ws_" + wid.replace("-", ""), token)
			.exchange().expectStatus().isOk();
		assertThat(received).singleElement().asString().startsWith("GET /?folder=%2Fhome |").contains("cookie=null");

		// The cookie of another workspace opens nothing here.
		String other = UUID.randomUUID().toString();
		client.get().uri("/workspaces/{wid}/", wid).cookie("pl_ws_" + other.replace("-", ""), token(other, 60, JWSAlgorithm.HS256, SECRET))
			.exchange().expectStatus().isUnauthorized();
	}

	@Test
	void aPathWithoutTheFinalSlashIsCompleted() {
		client.get().uri("/workspaces/{wid}", wid)
			.exchange().expectStatus().isFound().expectHeader().valueEquals(HttpHeaders.LOCATION, "/workspaces/" + wid + "/");
	}

	@Test
	void onlyWorkspaceIdsAreRouted() {
		client.get().uri("/workspaces/not-a-workspace/").header(HttpHeaders.AUTHORIZATION, "Bearer x").exchange().expectStatus().isNotFound();
		client.get().uri("/workspaces/").exchange().expectStatus().isNotFound();
		assertThat(received).isEmpty();
	}

	/** The URL exactly as written (the URI template methods would encode the "%" of "%2F" again). */
	private java.net.URI url(String pathAndQuery) {
		return java.net.URI.create("http://localhost:" + port + pathAndQuery);
	}

	private String token(String workspaceId, long secondsToLive, JWSAlgorithm algorithm, String secret) {
		return token(workspaceId, secondsToLive, algorithm, secret, "proctorlab-workspace", "workspace");
	}

	private String token(String workspaceId, long secondsToLive, JWSAlgorithm algorithm, String secret, String issuer, String type) {
		try {
			JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject("student").claim("typ", type).claim("wid", workspaceId)
				.issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(secondsToLive))).build();
			SignedJWT jwt = new SignedJWT(new JWSHeader(algorithm), claims);
			jwt.sign(new MACSigner(Base64.getDecoder().decode(secret)));
			return jwt.serialize();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

}
