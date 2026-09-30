package com.proctorlab.platform.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.proctorlab.platform.ApiTestSupport;

class AttemptApiTests extends ApiTestSupport {

	private String school;

	private Person teacher;

	private Person student;

	private String examId;

	/** Worth 2 points, correct answer b. */
	private String singleAnswer;

	/** Worth 3 points, correct answers a and c. */
	private String severalAnswers;

	@BeforeEach
	void examWithTwoQuestions() throws Exception {
		school = institution();
		teacher = person(school, "teacher");
		student = person(school, "student");
		examId = createExam(teacher, 30);
		singleAnswer = addQuestion(teacher, examId, 2, "b");
		severalAnswers = addQuestion(teacher, examId, 3, "a,c");
	}

	@Test
	void candidatesOnlySeeSessionsTheyAreInvitedTo() throws Exception {
		String sessionId = openSession(Duration.ofHours(2));
		mvc.perform(get("/api/my/sessions").with(student.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].sessionId").value(sessionId))
			.andExpect(jsonPath("$[0].questionCount").value(2))
			.andExpect(jsonPath("$[0].maxScore").value(5.0))
			.andExpect(jsonPath("$[0].attemptId").doesNotExist());
		mvc.perform(get("/api/my/sessions").with(person(school, "student").token()))
			.andExpect(jsonPath("$").isEmpty());
		mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(person(school, "student").token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"ANYONE\"}"))
			.andExpect(status().isNotFound());
	}

	@Test
	void startingNeedsTheAccessCodeAndHidesTheAnswerKey() throws Exception {
		String sessionId = openSession(Duration.ofHours(2));
		start(sessionId, "WRONG1")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.title").value("Wrong access code"));

		String attemptId = idOf(start(sessionId, accessCode(teacher, sessionId).toLowerCase())
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", containsString("/api/attempts/")))
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.deadline").value(clock.instant().plus(Duration.ofMinutes(30)).toString()))
			.andExpect(jsonPath("$.questions.length()").value(2))
			.andExpect(content().string(not(containsString("correct"))))
			.andReturn().getResponse().getContentAsString());

		// Starting again resumes the same attempt; the code is only checked the first time.
		start(sessionId, "WRONG1").andExpect(status().isOk()).andExpect(jsonPath("$.id").value(attemptId));
	}

	@Test
	void onlyOpensDuringTheSessionWindow() throws Exception {
		Instant now = clock.instant();
		String later = scheduleSession(teacher, examId, now.plus(Duration.ofHours(1)), now.plus(Duration.ofHours(3)));
		invite(teacher, later, student.email());
		start(later, accessCode(teacher, later)).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Not open yet"));

		clock.advance(Duration.ofHours(4));
		start(later, accessCode(teacher, later)).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Session closed"));
	}

	@Test
	void theDeadlineNeverPassesTheEndOfTheSession() throws Exception {
		String sessionId = openSession(Duration.ofMinutes(10));
		Instant sessionEnd = clock.instant().plus(Duration.ofMinutes(10));
		start(sessionId, accessCode(teacher, sessionId))
			.andExpect(jsonPath("$.deadline").value(sessionEnd.toString()));
	}

	@Test
	void gradesTheSavedAnswersOnSubmit() throws Exception {
		String attemptId = startedAttempt();
		answer(attemptId, singleAnswer, "\"b\"").andExpect(status().isNoContent());
		answer(attemptId, severalAnswers, "\"a\"").andExpect(status().isNoContent());   // incomplete: no points
		answer(attemptId, severalAnswers, "\"c\", \"a\"").andExpect(status().isNoContent()); // changed: now right

		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.answers['" + severalAnswers + "']").value(org.hamcrest.Matchers.contains("a", "c")))
			.andExpect(jsonPath("$.score").doesNotExist());

		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.autoSubmitted").value(false))
			.andExpect(jsonPath("$.score").value(5.0))
			.andExpect(jsonPath("$.maxScore").value(5.0));

		answer(attemptId, singleAnswer, "\"a\"").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Already submitted"));
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token())).andExpect(status().isConflict());
	}

	@Test
	void answersSavedAtTheSameTimeAreAllKept() throws Exception {
		String attemptId = startedAttempt();
		// The web app saves each question on its own, so a candidate answering quickly sends
		// overlapping requests. Several rounds, each changing both answers; the last one is right.
		for (int round = 0; round < 10; round++) {
			String single = round == 9 ? "\"b\"" : "\"a\"";
			String several = round % 2 == 0 ? "\"a\"" : "\"a\", \"c\"";
			try (var parallel = Executors.newVirtualThreadPerTaskExecutor()) {
				Future<Integer> first = parallel.submit(() -> answer(attemptId, singleAnswer, single)
					.andReturn().getResponse().getStatus());
				Future<Integer> second = parallel.submit(() -> answer(attemptId, severalAnswers, several)
					.andReturn().getResponse().getStatus());
				assertThat(List.of(first.get(), second.get())).as("round %d", round).containsOnly(204);
			}
		}
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token()))
			.andExpect(jsonPath("$.score").value(5.0));
	}

	@Test
	void awardsNothingForAWrongOrMissingAnswer() throws Exception {
		String attemptId = startedAttempt();
		answer(attemptId, singleAnswer, "\"a\"");
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token()))
			.andExpect(jsonPath("$.score").value(0.0));
	}

	@Test
	void rejectsAnswersThatDoNotFitTheQuestion() throws Exception {
		String attemptId = startedAttempt();
		answer(attemptId, singleAnswer, "\"z\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Unknown option"));
		answer(attemptId, singleAnswer, "\"a\", \"b\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("One answer only"));
		answer(attemptId, java.util.UUID.randomUUID().toString(), "\"a\"").andExpect(status().isNotFound());
	}

	@Test
	void keepsEachAttemptPrivate() throws Exception {
		String attemptId = startedAttempt();
		mvc.perform(get("/api/attempts/{id}", attemptId).with(person(school, "student").token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/attempts/{id}", attemptId).with(person(institution(), "student").token())).andExpect(status().isNotFound());
	}

	@Test
	void afterTheDeadlineChangesAreRejectedAndSavedAnswersSubmitted() throws Exception {
		String attemptId = startedAttempt();
		Instant deadline = clock.instant().plus(Duration.ofMinutes(30));
		answer(attemptId, singleAnswer, "\"b\"").andExpect(status().isNoContent());

		clock.advance(Duration.ofMinutes(31));
		answer(attemptId, severalAnswers, "\"a\", \"c\"")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Time is up"));
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.autoSubmitted").value(true))
			.andExpect(jsonPath("$.submittedAt").value(deadline.toString()))
			.andExpect(jsonPath("$.score").value(2.0));
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Already submitted"));
	}

	@Test
	void aLateSubmitIsRejectedButTheSavedAnswersCount() throws Exception {
		String attemptId = startedAttempt();
		answer(attemptId, singleAnswer, "\"b\"");
		clock.advance(Duration.ofMinutes(45));
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Time is up"));
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.score").value(2.0));
	}

	@Test
	void teachersGetResultsAsJsonOrCsv() throws Exception {
		String sessionId = openSession(Duration.ofHours(2));
		Person absent = person(school, "student");
		invite(teacher, sessionId, absent.email());
		String attemptId = idOf(start(sessionId, accessCode(teacher, sessionId)).andReturn().getResponse().getContentAsString());
		answer(attemptId, singleAnswer, "\"b\"");
		mvc.perform(post("/api/attempts/{id}/submit", attemptId).with(student.token())).andExpect(status().isOk());

		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[?(@.email == '" + student.email() + "')].status").value("SUBMITTED"))
			.andExpect(jsonPath("$[?(@.email == '" + student.email() + "')].score").value(2.0))
			.andExpect(jsonPath("$[?(@.email == '" + absent.email() + "')].status").value("NOT_STARTED"));

		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(teacher.token()).accept("text/csv"))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith("text/csv"))
			.andExpect(header().string("Content-Disposition", startsWith("attachment")))
			.andExpect(content().string(startsWith("email,name,status,started_at,submitted_at,auto_submitted,score,max_score\r\n")))
			.andExpect(content().string(containsString(student.email() + ",Test student,SUBMITTED,")))
			.andExpect(content().string(containsString(absent.email() + ",,NOT_STARTED,,,false,,5.00")));

		mvc.perform(get("/api/sessions/{id}/results", sessionId).with(student.token())).andExpect(status().isForbidden());
	}

	private String openSession(Duration remaining) throws Exception {
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(remaining));
		invite(teacher, sessionId, student.email());
		return sessionId;
	}

	private String startedAttempt() throws Exception {
		String sessionId = openSession(Duration.ofHours(2));
		return idOf(start(sessionId, accessCode(teacher, sessionId)).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString());
	}

	private ResultActions start(String sessionId, String accessCode) throws Exception {
		return mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token())
			.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"%s\"}".formatted(accessCode)));
	}

	private ResultActions answer(String attemptId, String itemId, String selected) throws Exception {
		return mvc.perform(put("/api/attempts/{id}/answers/{itemId}", attemptId, itemId).with(student.token())
			.contentType(MediaType.APPLICATION_JSON).content("{\"selected\": [%s]}".formatted(selected)));
	}

}
