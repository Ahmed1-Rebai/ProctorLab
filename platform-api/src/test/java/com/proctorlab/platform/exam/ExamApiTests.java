package com.proctorlab.platform.exam;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.platform.ApiTestSupport;

class ExamApiTests extends ApiTestSupport {

	private static final String JAVA_EXAM = """
			{"title": "Java basics", "description": "Midterm", "durationMinutes": 60, "securityLevel": "BROWSER"}
			""";

	private static final String MCQ = """
			{"points": 2, "content": {"type": "MCQ", "prompt": "Which keyword creates an object?",
			  "multipleAnswers": false,
			  "options": [{"id": "a", "text": "class", "correct": false},
			              {"id": "b", "text": "new", "correct": true}]}}
			""";

	@Test
	void teacherCreatesAnExamAndAddsQuestions() throws Exception {
		RequestPostProcessor teacher = user(institution(), "teacher");
		String examId = createExam(teacher);

		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher).contentType(MediaType.APPLICATION_JSON).content(MCQ))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/exams/" + examId + "/items/")))
			.andExpect(jsonPath("$.content.type").value("MCQ"))
			.andExpect(jsonPath("$.content.options[1].correct").value(true));

		mvc.perform(get("/api/exams/{id}", examId).with(teacher))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].content.prompt").value("Which keyword creates an object?"))
			.andExpect(jsonPath("$.totalPoints").value(2.0));

		mvc.perform(get("/api/exams").with(teacher))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].id").value(examId))
			.andExpect(jsonPath("$[0].itemCount").value(1));
	}

	@Test
	void anotherInstitutionCannotSeeOrChangeTheExam() throws Exception {
		String examId = createExam(user(institution(), "teacher"));
		RequestPostProcessor outsider = user(institution(), "teacher");

		mvc.perform(get("/api/exams/{id}", examId).with(outsider))
			.andExpect(status().isNotFound())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.title").value("Exam not found"));
		mvc.perform(get("/api/exams").with(outsider))
			.andExpect(jsonPath("$[*].id", not(hasItem(examId))));
		mvc.perform(put("/api/exams/{id}", examId).with(outsider).contentType(MediaType.APPLICATION_JSON).content(JAVA_EXAM))
			.andExpect(status().isNotFound());
		mvc.perform(delete("/api/exams/{id}", examId).with(outsider))
			.andExpect(status().isNotFound());
	}

	@Test
	void rejectsASingleAnswerQuestionWithTwoCorrectOptions() throws Exception {
		RequestPostProcessor teacher = user(institution(), "teacher");
		String examId = createExam(teacher);
		String twoCorrect = MCQ.replace("\"correct\": false", "\"correct\": true");

		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher).contentType(MediaType.APPLICATION_JSON).content(twoCorrect))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.title").value("Invalid request"))
			.andExpect(jsonPath("$.errors[0].field").value("content.answerKeyValid"));
	}

	@Test
	void reportsEveryInvalidExamField() throws Exception {
		mvc.perform(post("/api/exams").with(user(institution(), "teacher")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "", "durationMinutes": 0, "securityLevel": "BROWSER"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("title")))
			.andExpect(jsonPath("$.errors[*].field", hasItem("durationMinutes")));
	}

	@Test
	void namesAMissingRequiredField() throws Exception {
		RequestPostProcessor teacher = user(institution(), "teacher");
		mvc.perform(post("/api/exams").with(teacher).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title": "Java basics", "securityLevel": "BROWSER"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.errors[0].field").value("durationMinutes"));

		mvc.perform(post("/api/exams/{id}/items", createExam(teacher)).with(teacher).contentType(MediaType.APPLICATION_JSON)
				.content(MCQ.replace(", \"correct\": true", "")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("content.options[1].correct"));
	}

	@Test
	void studentsCannotManageExams() throws Exception {
		mvc.perform(get("/api/exams").with(user(institution(), "student")))
			.andExpect(status().isForbidden());
	}

	@Test
	void refusesAccountsWithoutInstitution() throws Exception {
		mvc.perform(get("/api/exams").with(jwt().jwt(token -> token.subject("lost-user"))
				.authorities(new SimpleGrantedAuthority("ROLE_teacher"))))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.title").value("No institution"));
	}

	private String createExam(RequestPostProcessor teacher) throws Exception {
		String body = mvc.perform(post("/api/exams").with(teacher).contentType(MediaType.APPLICATION_JSON).content(JAVA_EXAM))
			.andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	private static RequestPostProcessor user(String institution, String role) {
		String subject = role + "-" + UUID.randomUUID();
		return jwt().jwt(token -> token.subject(subject)
				.claim("preferred_username", subject)
				.claim("name", "Test " + role)
				.claim("email", subject + "@proctorlab.test")
				.claim("institutions", List.of(institution)))
			.authorities(new SimpleGrantedAuthority("ROLE_" + role));
	}

}
