package com.proctorlab.platform.exam;

import static org.hamcrest.Matchers.not;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mock.web.MockMultipartFile;

import com.proctorlab.platform.ApiTestSupport;

class SessionApiTests extends ApiTestSupport {

	@Test
	void schedulesASessionWithAnAccessCodeAndACopyOfTheExam() throws Exception {
		Person teacher = person(institution(), "teacher");
		String examId = createExam(teacher, 45);
		String questionId = addQuestion(teacher, examId, 2, "b");
		Instant now = clock.instant();

		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(5)), now.plus(Duration.ofHours(2)));
		mvc.perform(get("/api/sessions/{id}", sessionId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Java basics"))
			.andExpect(jsonPath("$.accessCode", matchesPattern("[A-HJ-NP-Z2-9]{6}")))
			.andExpect(jsonPath("$.status").value("OPEN"))
			.andExpect(jsonPath("$.durationMinutes").value(45))
			.andExpect(jsonPath("$.maxScore").value(2.0));

		// Editing the exam afterwards does not change the scheduled session.
		mvc.perform(put("/api/exams/{id}/items/{itemId}", examId, questionId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"points": 9, "content": {"type": "MCQ", "prompt": "Changed", "multipleAnswers": false,
						 "options": [{"id": "a", "text": "x", "correct": true}, {"id": "b", "text": "y", "correct": false}]}}
						"""))
			.andExpect(status().isOk());
		mvc.perform(get("/api/sessions/{id}", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$.maxScore").value(2.0));

		mvc.perform(get("/api/exams/{id}/sessions", examId).with(teacher.token()))
			.andExpect(jsonPath("$[0].id").value(sessionId))
			.andExpect(jsonPath("$[0].candidateCount").value(0));
	}

	@Test
	void refusesAnExamWithoutQuestions() throws Exception {
		Person teacher = person(institution(), "teacher");
		String examId = createExam(teacher, 30);
		Instant now = clock.instant();
		mvc.perform(post("/api/exams/{id}/sessions", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(now, now.plus(Duration.ofHours(1)))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Exam has no questions"));
	}

	@Test
	void refusesAWindowThatIsBackwardsOrOver() throws Exception {
		Person teacher = person(institution(), "teacher");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();

		mvc.perform(post("/api/exams/{id}/sessions", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(now.plus(Duration.ofHours(2)), now.plus(Duration.ofHours(1)))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("endsAfterStart")));
		mvc.perform(post("/api/exams/{id}/sessions", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(now.minus(Duration.ofHours(3)), now.minus(Duration.ofHours(1)))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.title").value("Invalid window"));
	}

	@Test
	void invitesCandidatesOnceAndEmailsEachOfThem() throws Exception {
		Person teacher = person(institution(), "teacher");
		String sessionId = openSession(teacher);

		mvc.perform(post("/api/sessions/{id}/candidates", sessionId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"emails\": [\"Amira@School.tn\", \"amira@school.tn; sami@school.tn\", \"not-an-email\"]}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.added", contains("amira@school.tn", "sami@school.tn")))
			.andExpect(jsonPath("$.invalid", contains("not-an-email")));
		mvc.perform(post("/api/sessions/{id}/candidates", sessionId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"emails\": [\"sami@school.tn\"]}"))
			.andExpect(jsonPath("$.alreadyInvited", contains("sami@school.tn")))
			.andExpect(jsonPath("$.added").isEmpty());

		for (String email : new String[] { "amira@school.tn", "sami@school.tn" }) {
			verify(mailSender, timeout(5000)).send(argThat((SimpleMailMessage mail) ->
					Arrays.asList(mail.getTo()).contains(email) && mail.getText().contains("Java basics")));
		}
		mvc.perform(get("/api/sessions/{id}", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$.candidates[*].email", contains("amira@school.tn", "sami@school.tn")));

		mvc.perform(delete("/api/sessions/{id}/candidates/{email}", sessionId, "sami@school.tn").with(teacher.token()))
			.andExpect(status().isNoContent());
		mvc.perform(get("/api/sessions/{id}", sessionId).with(teacher.token()))
			.andExpect(jsonPath("$.candidates[*].email", contains("amira@school.tn")));
	}

	@Test
	void importsTheEmailColumnOfACsvFile() throws Exception {
		Person teacher = person(institution(), "teacher");
		String sessionId = openSession(teacher);
		MockMultipartFile csv = new MockMultipartFile("file", "class.csv", "text/csv",
				"name,email,group\nAmira Ben Salah,amira@school.tn,A\nSami,sami@school.tn,B\n".getBytes());

		mvc.perform(multipart("/api/sessions/{id}/candidates/import", sessionId).file(csv).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.added", contains("amira@school.tn", "sami@school.tn")))
			.andExpect(jsonPath("$.invalid").isEmpty());
	}

	@Test
	void keepsSessionsInsideTheirInstitution() throws Exception {
		Person teacher = person(institution(), "teacher");
		String sessionId = openSession(teacher);

		mvc.perform(get("/api/sessions/{id}", sessionId).with(person(institution(), "teacher").token()))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/sessions/{id}", sessionId).with(person(institution(), "student").token()))
			.andExpect(status().isForbidden());
	}

	@Test
	void removingAnExamDeletesItWithItsUnusedSessions() throws Exception {
		Person teacher = person(institution(), "teacher");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.plus(Duration.ofDays(1)), now.plus(Duration.ofDays(1).plusHours(1)));
		invite(teacher, sessionId, "someone@proctorlab.test");
		mvc.perform(get("/api/exams").with(teacher.token())).andExpect(jsonPath("$[0].sessionCount").value(1));

		mvc.perform(delete("/api/exams/{id}", examId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.outcome").value("DELETED"));
		mvc.perform(get("/api/exams/{id}", examId).with(teacher.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/sessions/{id}", sessionId).with(teacher.token())).andExpect(status().isNotFound());
	}

	@Test
	void removingAnExamWithResultsArchivesItAndKeepsTheResults() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		Person student = person(school, "student");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(1)));
		invite(teacher, sessionId, student.email());
		mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId))))
			.andExpect(status().isCreated());

		mvc.perform(delete("/api/exams/{id}", examId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.outcome").value("ARCHIVED"));
		mvc.perform(get("/api/exams").with(teacher.token())).andExpect(jsonPath("$[*].id", not(hasItem(examId))));
		mvc.perform(get("/api/exams?archived=true").with(teacher.token())).andExpect(jsonPath("$[*].id", hasItem(examId)));
		mvc.perform(get("/api/exams/{id}", examId).with(teacher.token())).andExpect(jsonPath("$.archived").value(true));
		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].email").value(student.email()));

		mvc.perform(post("/api/exams/{id}/restore", examId).with(teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.archived").value(false));
		mvc.perform(get("/api/exams").with(teacher.token())).andExpect(jsonPath("$[*].id", hasItem(examId)));
	}

	@Test
	void returnsTheSessionLocation() throws Exception {
		Person teacher = person(institution(), "teacher");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		mvc.perform(post("/api/exams/{id}/sessions", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\": \"Group A\", \"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(now, now.plus(Duration.ofHours(1)))))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", matchesPattern(".*/api/sessions/[0-9a-f-]{36}")))
			.andExpect(jsonPath("$.title").value("Group A"));
	}

	private String openSession(Person teacher) throws Exception {
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		return scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(2)));
	}

}
