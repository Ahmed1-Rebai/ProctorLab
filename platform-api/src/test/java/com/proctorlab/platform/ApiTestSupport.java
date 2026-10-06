package com.proctorlab.platform;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;

/**
 * Shared setup for API tests: real PostgreSQL (Testcontainers), a clock tests can move, and a mocked
 * mail server. All API test classes share one application context and one database.
 */
// The mail server is mocked, so there is nothing for the mail health check to check. The heartbeat
// watch and the workspace jobs do not run on their own: tests call them after moving the clock.
@SpringBootTest(properties = { "management.health.mail.enabled=false", "proctorlab.proctoring.heartbeat-watch=false",
		"proctorlab.workspaces.jobs=false", "proctorlab.billing.test-gateway-delay=0ms" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ApiTestSupport.ClockOverride.class })
public abstract class ApiTestSupport {

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockOverride {

		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock();
		}

	}

	/** A signed-in person: their email and the request post-processor carrying their token. */
	public record Person(String email, RequestPostProcessor token) {
	}

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected MutableClock clock;

	@MockitoBean
	protected JavaMailSender mailSender;

	/** A unique institution per test, so tests never see each other's data. */
	protected static String institution() {
		return "school-" + UUID.randomUUID().toString().substring(0, 8);
	}

	protected static Person person(String institution, String role) {
		String subject = role + "-" + UUID.randomUUID();
		String email = subject + "@proctorlab.test";
		return new Person(email, jwt().jwt(token -> token.subject(subject)
				.claim("preferred_username", subject)
				.claim("name", "Test " + role)
				.claim("email", email)
				.claim("institutions", List.of(institution)))
			.authorities(new SimpleGrantedAuthority("ROLE_" + role)));
	}

	protected String createExam(Person teacher, int durationMinutes) throws Exception {
		return createExam(teacher, durationMinutes, "BROWSER");
	}

	protected String createExam(Person teacher, int durationMinutes, String securityLevel) throws Exception {
		return idOf(mvc.perform(post("/api/exams").with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Java basics", "description": "No documents.", "durationMinutes": %d, "securityLevel": "%s"}
						""".formatted(durationMinutes, securityLevel)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
	}

	/** Adds a question worth {@code points}; the correct options are given as ids, e.g. "b" or "a,c". */
	protected String addQuestion(Person teacher, String examId, int points, String correct) throws Exception {
		boolean multiple = correct.contains(",");
		String options = String.join(",", List.of("a", "b", "c").stream()
			.map(id -> "{\"id\": \"%s\", \"text\": \"Option %s\", \"correct\": %s}".formatted(id, id, correct.contains(id)))
			.toList());
		return idOf(mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"points": %d, "content": {"type": "MCQ", "prompt": "Pick %s", "multipleAnswers": %s, "options": [%s]}}
						""".formatted(points, correct, multiple, options)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
	}

	protected String scheduleSession(Person teacher, String examId, Instant startsAt, Instant endsAt) throws Exception {
		return idOf(mvc.perform(post("/api/exams/{id}/sessions", examId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(startsAt, endsAt)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
	}

	protected void invite(Person teacher, String sessionId, String... emails) throws Exception {
		mvc.perform(post("/api/sessions/{id}/candidates", sessionId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"emails\": [%s]}".formatted(String.join(",", List.of(emails).stream().map(e -> '"' + e + '"').toList()))))
			.andExpect(status().isOk());
	}

	protected String accessCode(Person teacher, String sessionId) throws Exception {
		return JsonPath.read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.get("/api/sessions/{id}", sessionId).with(teacher.token()))
			.andReturn().getResponse().getContentAsString(), "$.accessCode");
	}

	protected static String idOf(String json) {
		return JsonPath.read(json, "$.id");
	}

}
