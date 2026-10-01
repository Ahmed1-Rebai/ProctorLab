package com.proctorlab.platform.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.proctorlab.platform.ApiTestSupport;

/**
 * A whole class starting the exam at the same moment. Each start publishes an event, which needs a
 * second database connection while the first is held: without a limit on concurrent requests, more
 * simultaneous starts than there are connections exhaust the pool and every one of them fails.
 */
class StartBurstTests extends ApiTestSupport {

	private static final int STUDENTS = 80;

	@Test
	void manyStudentsStartingTogetherAllGetTheirAttempt() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		String sessionId = scheduleSession(teacher, examId, Instant.now().minus(Duration.ofMinutes(1)), Instant.now().plus(Duration.ofHours(1)));
		List<Person> students = new ArrayList<>();
		for (int i = 0; i < STUDENTS; i++) {
			students.add(person(school, "student"));
		}
		invite(teacher, sessionId, students.stream().map(Person::email).toArray(String[]::new));
		String code = accessCode(teacher, sessionId);

		long begin = System.nanoTime();
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<Integer>> statuses = students.stream().map(student -> executor.submit(() -> mvc.perform(
					post("/api/sessions/{id}/attempts", sessionId).with(student.token()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"accessCode\": \"%s\"}".formatted(code)))
				.andReturn().getResponse().getStatus())).toList();
			for (Future<Integer> status : statuses) {
				assertThat(status.get()).isEqualTo(201);
			}
		}
		assertThat(Duration.ofNanos(System.nanoTime() - begin)).as("no request waited for the pool's timeout (30 s)").isLessThan(Duration.ofSeconds(20));
	}

}
