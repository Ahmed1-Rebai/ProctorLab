package com.proctorlab.platform.client;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.ApiTestSupport;

class SecureClientApiTests extends ApiTestSupport {

	private static final String READY = """
			{"clientVersion": "0.1.0", "os": "Linux 6.14", "displays": 1, "blockedApps": [],
			 "virtualMachine": false, "virtualCamera": false, "camera": true, "microphone": true}
			""";

	private Person teacher;

	private Person student;

	private String sessionId;

	private String questionId;

	@BeforeEach
	void secureClientSession() throws Exception {
		String school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		String examId = createExam(teacher, 30, "SECURE_CLIENT");
		questionId = addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();
		sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
	}

	@Test
	void theLaunchLinkWorksOnlyOnce() throws Exception {
		String ticket = JsonPath.read(launch().andExpect(status().isOk())
			.andExpect(jsonPath("$.launchUrl", startsWith("proctorlab://launch?ticket=")))
			.andExpect(jsonPath("$.launchUrl", containsString("&api=http%3A%2F%2Flocalhost%3A8000")))
			.andReturn().getResponse().getContentAsString(), "$.ticket");

		exchange(ticket).andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
		exchange(ticket).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.title").value("Invalid launch link"))
			.andExpect(jsonPath("$.detail", containsString("already used")));
		exchange("made-up-ticket").andExpect(status().isUnauthorized());
	}

	@Test
	void theLaunchLinkExpiresAfterAMinute() throws Exception {
		String ticket = JsonPath.read(launch().andReturn().getResponse().getContentAsString(), "$.ticket");
		clock.advance(Duration.ofSeconds(61));
		exchange(ticket).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail", containsString("expired")));
	}

	@Test
	void theWebBrowserCannotTakeASecureClientExam() throws Exception {
		mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId))))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.title").value("Secure Client required"));
		mvc.perform(get("/api/my/sessions").with(student.token()))
			.andExpect(jsonPath("$[0].securityLevel").value("SECURE_CLIENT"));
	}

	@Test
	void theSecureClientStartsOnlyAfterAPassingSystemCheck() throws Exception {
		String token = clientToken();
		mvc.perform(get("/api/client/session").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.session.sessionId").value(sessionId))
			.andExpect(jsonPath("$.candidateEmail").value(student.email()))
			.andExpect(jsonPath("$.blockedApps", hasItem("discord")));

		String twoScreensAndDiscord = READY.replace("\"displays\": 1", "\"displays\": 2").replace("\"blockedApps\": []", "\"blockedApps\": [\"discord\"]");
		startFromClient(token, twoScreensAndDiscord)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("System check failed"))
			.andExpect(jsonPath("$.detail", containsString("Disconnect every screen except one (2 detected).")))
			.andExpect(jsonPath("$.detail", containsString("Close these programs: discord.")));

		String attemptId = JsonPath.read(startFromClient(token, READY).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(put("/api/attempts/{id}/answers/{itemId}", attemptId, questionId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"selected\": [\"b\"]}"))
			.andExpect(status().isNoContent());
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.score").value(2.0));

		// The same attempt stays closed to the web browser.
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.title").value("Secure Client required"));
	}

	@Test
	void clientTokensOnlyOpenTheExamEndpoints() throws Exception {
		String token = clientToken();
		for (String path : new String[] { "/api/me", "/api/my/sessions", "/api/exams" }) {
			mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isForbidden());
		}
		String tampered = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");
		mvc.perform(get("/api/client/session").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void browserExamsDoNotUseTheSecureClient() throws Exception {
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		String browserSession = scheduleSession(teacher, examId, now, now.plus(Duration.ofHours(1)));
		invite(teacher, browserSession, student.email());
		mvc.perform(post("/api/sessions/{id}/launch-ticket", browserSession).with(student.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Browser exam"));
	}

	private ResultActions launch() throws Exception {
		return mvc.perform(post("/api/sessions/{id}/launch-ticket", sessionId).with(student.token()));
	}

	private ResultActions exchange(String ticket) throws Exception {
		return mvc.perform(post("/api/client/tokens").contentType(MediaType.APPLICATION_JSON)
			.content("{\"ticket\": \"%s\"}".formatted(ticket)));
	}

	private String clientToken() throws Exception {
		String ticket = JsonPath.read(launch().andReturn().getResponse().getContentAsString(), "$.ticket");
		return JsonPath.read(exchange(ticket).andReturn().getResponse().getContentAsString(), "$.token");
	}

	private ResultActions startFromClient(String token, String systemCheck) throws Exception {
		return mvc.perform(post("/api/client/attempts").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"accessCode\": \"%s\", \"systemCheck\": %s}".formatted(accessCode(teacher, sessionId), systemCheck)));
	}

}
