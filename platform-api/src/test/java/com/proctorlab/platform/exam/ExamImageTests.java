package com.proctorlab.platform.exam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.ApiTestSupport;

class ExamImageTests extends ApiTestSupport {

	/** The smallest valid PNG: one transparent pixel. */
	private static final byte[] PNG = Base64.getDecoder().decode(
			"iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

	private String upload(Person teacher, String examId, byte[] bytes, int status) throws Exception {
		return mvc.perform(multipart("/api/exams/{id}/images", examId).file(new MockMultipartFile("file", "diagram.png", "image/png", bytes))
				.with(teacher.token()))
			.andExpect(status().is(status)).andReturn().getResponse().getContentAsString();
	}

	@Test
	void aQuestionShowsAPictureToItsCandidates() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		Person student = person(school, "student");
		String examId = createExam(teacher, 30);
		String imageId = JsonPath.read(upload(teacher, examId, PNG, 201), "$.id");
		assertThat(JsonPath.<String>read(upload(teacher, examId, PNG, 201), "$.contentType")).isEqualTo("image/png");

		String item = """
				{"points": 1, "content": {"type": "MCQ", "prompt": "What does the diagram show?", "multipleAnswers": false, "imageId": "%s",
				  "options": [{"id": "a", "text": "A queue", "correct": true}, {"id": "b", "text": "A stack", "correct": false}]}}
				""".formatted(imageId);
		String itemId = JsonPath.read(mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token())
				.contentType(MediaType.APPLICATION_JSON).content(item))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.content.imageId").value(imageId))
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(get("/api/exams/{id}/images/{image}", examId, imageId).with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.contentType").value("image/png"))
			.andExpect(jsonPath("$.data").value(Base64.getEncoder().encodeToString(PNG)));

		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(1)));
		invite(teacher, sessionId, student.email());
		String attemptId = JsonPath.read(mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"%s\"}".formatted(accessCode(teacher, sessionId))))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.questions[0].hasImage").value(true))
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(get("/api/attempts/{id}/questions/{item}/image", attemptId, itemId).with(student.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value(Base64.getEncoder().encodeToString(PNG)));
		// Another candidate cannot read it through someone else's attempt.
		mvc.perform(get("/api/attempts/{id}/questions/{item}/image", attemptId, itemId).with(person(school, "student").token()))
			.andExpect(status().isNotFound());
	}

	@Test
	void onlyPicturesOfTheSameExamUpToTwoMegabytes() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		String examId = createExam(teacher, 30);
		upload(teacher, examId, "not a picture at all".getBytes(), 400);
		byte[] large = new byte[2 * 1024 * 1024 + 1];
		System.arraycopy(PNG, 0, large, 0, PNG.length);
		upload(teacher, examId, large, 400);

		String other = createExam(teacher, 30);
		String foreign = JsonPath.read(upload(teacher, other, PNG, 201), "$.id");
		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON).content("""
				{"points": 1, "content": {"type": "MCQ", "prompt": "Q", "multipleAnswers": false, "imageId": "%s",
				  "options": [{"id": "a", "text": "A", "correct": true}, {"id": "b", "text": "B", "correct": false}]}}
				""".formatted(foreign)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.title").value("Unknown picture"));
		mvc.perform(get("/api/exams/{id}/images/{image}", examId, foreign).with(teacher.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/exams/{id}/images/{image}", other, foreign).with(person(institution(), "teacher").token()))
			.andExpect(status().isNotFound());
	}

}
