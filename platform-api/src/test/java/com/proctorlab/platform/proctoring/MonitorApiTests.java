package com.proctorlab.platform.proctoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.SecureClientTestSupport;

class MonitorApiTests extends SecureClientTestSupport {

	@Autowired
	JdbcClient jdbc;

	private String school;

	private Person teacher;

	private Person student;

	private Person absent;

	private String sessionId;

	private String questionId;

	private String token;

	private String attemptId;

	/** A Secure Client session with two candidates; one of them has started (and is checking in). */
	@BeforeEach
	void liveSession() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		absent = person(school, "student");
		String examId = createExam(teacher, 30, "SECURE_CLIENT");
		questionId = addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();
		sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
		invite(teacher, sessionId, student.email());
		invite(teacher, sessionId, absent.email());
		token = clientToken(student, sessionId);
		attemptId = startInSecureClient(token, accessCode(teacher, sessionId));
	}

	@Test
	void eachSeatShowsWhereItsCandidateIs() throws Exception {
		monitor()
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.seats.length()").value(2))
			.andExpect(jsonPath("$.seats[?(@.email == '%s')].status".formatted(absent.email())).value("NOT_STARTED"))
			.andExpect(jsonPath("$.seats[?(@.email == '%s')].status".formatted(student.email())).value("CHECKING_IN"))
			.andExpect(jsonPath("$.seats[?(@.email == '%s')].attemptId".formatted(student.email())).value(attemptId));

		submitCheckIn(token, attemptId);
		monitor().andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].status".formatted(attemptId)).value("CHECK_IN_WAITING"));

		approve();
		monitor()
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].status".formatted(attemptId)).value("IN_PROGRESS"))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].online".formatted(attemptId)).value(true))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].level".formatted(attemptId)).value("LOW"));
	}

	@Test
	void aPhoneTurnsTheSeatRedUntilTheProctorDismissesIt() throws Exception {
		checkInApproved(teacher, token, attemptId);
		Monitoring monitoring = startMonitoring(token, attemptId); // a restart: CLIENT_RESTARTED, weight 15
		sendBatch(token, attemptId, monitoring, 1, """
				{"type": "PHONE_DETECTED", "at": "%s", "data": {"confidence": 0.8}}""".formatted(clock.instant()))
			.andExpect(status().isAccepted());

		String snapshot = monitor()
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].level".formatted(attemptId)).value("HIGH"))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].risk".formatted(attemptId)).value(75))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].lastFlag.type".formatted(attemptId)).value("PHONE_DETECTED"))
			.andExpect(jsonPath("$.alerts[*].type", containsInAnyOrder("PHONE_DETECTED", "CLIENT_RESTARTED")))
			.andReturn().getResponse().getContentAsString();
		List<String> phone = JsonPath.read(snapshot, "$.alerts[?(@.type == 'PHONE_DETECTED')].eventId");

		mvc.perform(patch("/api/events/{id}", phone.getFirst()).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\": \"DISMISSED\", \"note\": \"A calculator, allowed for this exam.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.review").value("DISMISSED"));
		monitor()
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].risk".formatted(attemptId)).value(15))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].level".formatted(attemptId)).value("LOW"))
			.andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].flags".formatted(attemptId)).value(1));
		mvc.perform(get("/api/attempts/{id}/events", attemptId).with(teacher.token()))
			.andExpect(jsonPath("$[?(@.type == 'PHONE_DETECTED')].reviewNote").value("A calculator, allowed for this exam."));
		assertThat(audit(phone.getFirst())).containsExactly("EVENT_DISMISSED");
	}

	@Test
	void warningsReachTheCandidateAndAreRecorded() throws Exception {
		checkInApproved(teacher, token, attemptId);
		mvc.perform(post("/api/attempts/{id}/messages", attemptId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"kind\": \"WARNING\", \"text\": \"Please keep your eyes on your screen.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("WARNING"));
		asClient(token, get("/api/attempts/{id}/messages", attemptId))
			.andExpect(jsonPath("$[0].kind").value("WARNING"))
			.andExpect(jsonPath("$[0].text").value("Please keep your eyes on your screen."));
		mvc.perform(get("/api/attempts/{id}/events", attemptId).with(teacher.token()))
			.andExpect(jsonPath("$[*].type", hasItem("WARNING_SENT")));
		assertThat(audit(attemptId)).contains("CHECKIN_APPROVED", "CANDIDATE_WARNED");
	}

	@Test
	void theProctorCanEndAnAttempt() throws Exception {
		checkInApproved(teacher, token, attemptId);
		answer().andExpect(status().isNoContent());
		mvc.perform(post("/api/attempts/{id}/terminate", attemptId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"A second person helped you.\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("TERMINATED"));

		asClient(token, get("/api/attempts/{id}", attemptId))
			.andExpect(jsonPath("$.status").value("TERMINATED"))
			.andExpect(jsonPath("$.score").value(2.0)); // the answer saved before still counts
		answer().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Exam ended"));
		asClient(token, get("/api/attempts/{id}/messages", attemptId))
			.andExpect(jsonPath("$[0].text").value("A second person helped you."));
		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$[?(@.attemptId == '%s')].status".formatted(attemptId)).value("TERMINATED"));
		monitor().andExpect(jsonPath("$.seats[?(@.attemptId == '%s')].status".formatted(attemptId)).value("TERMINATED"));
		mvc.perform(post("/api/attempts/{id}/terminate", attemptId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"Again.\"}"))
			.andExpect(status().isConflict());
		assertThat(audit(attemptId)).contains("ATTEMPT_TERMINATED");
	}

	@Test
	void proctorsWatchTheSessionToo() throws Exception {
		mvc.perform(get("/api/sessions/{id}/monitor", sessionId).with(person(school, "proctor").token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").isString())
			.andExpect(jsonPath("$.examTitle").isString())
			.andExpect(jsonPath("$.seats.length()").value(2));
	}

	@Test
	void onlyStaffOfTheInstitutionWatchAndAct() throws Exception {
		mvc.perform(get("/api/sessions/{id}/monitor", sessionId).with(student.token())).andExpect(status().isForbidden());
		Person outsider = person(institution(), "teacher");
		mvc.perform(get("/api/sessions/{id}/monitor", sessionId).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(post("/api/attempts/{id}/messages", attemptId).with(outsider.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"kind\": \"MESSAGE\", \"text\": \"Hello\"}"))
			.andExpect(status().isNotFound());
		asClient(token, post("/api/attempts/{id}/terminate", attemptId).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\": \"No.\"}"))
			.andExpect(status().isForbidden());
		mvc.perform(patch("/api/events/{id}", UUID.randomUUID()).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\": \"CONFIRMED\"}"))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/attempts/{id}/messages", attemptId).with(person(school, "student").token()))
			.andExpect(status().isNotFound());
	}

	private ResultActions monitor() throws Exception {
		return mvc.perform(get("/api/sessions/{id}/monitor", sessionId).with(teacher.token()));
	}

	private void approve() throws Exception {
		mvc.perform(post("/api/attempts/{id}/checkin/approve", attemptId).with(teacher.token())).andExpect(status().isOk());
	}

	private ResultActions answer() throws Exception {
		return asClient(token, put("/api/attempts/{id}/answers/{itemId}", attemptId, questionId)
			.contentType(MediaType.APPLICATION_JSON).content("{\"selected\": [\"b\"]}"));
	}

	private List<String> audit(String targetId) {
		return jdbc.sql("select action from audit_log where target_id = :id order by at")
			.param("id", UUID.fromString(targetId)).query(String.class).list();
	}

}
