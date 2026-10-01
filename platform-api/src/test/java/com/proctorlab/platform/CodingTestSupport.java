package com.proctorlab.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.EnvironmentBuilt;
import com.proctorlab.contracts.GradeCode;
import com.proctorlab.contracts.GradeFinished;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.ProvisionWorkspace;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.TestResult;
import com.proctorlab.contracts.TestResult.Status;
import com.proctorlab.contracts.WorkspaceReady;

/**
 * Exams with a coding task, for the tests of workspaces and grading. The Runner Node is played by the
 * test: a queue receives the commands the API sends, and the test publishes the events the runner would report.
 */
@TestPropertySource(properties = { "proctorlab.workspaces.capacity=5", "proctorlab.workspaces.run-queue-limit=3" })
public abstract class CodingTestSupport extends ApiTestSupport {

	protected static final String IMAGE_PREFIX = "localhost:5000/proctorlab/env-";

	protected static final String HIDDEN_TEST = "src/test/java/exam/HiddenCalculatorTest.java";

	protected static final String SOLUTION = "src/main/java/exam/Calculator.java";

	@Autowired
	protected RabbitTemplate rabbit;

	@Autowired
	protected AmqpAdmin admin;

	@Autowired
	protected JdbcClient jdbc;

	/** An institution with a teacher and an environment (built once a test asks for it). */
	public static final class School {

		public final String id;

		public final Person teacher;

		public String environmentId;

		public String image;

		School(String id, Person teacher) {
			this.id = id;
			this.teacher = teacher;
		}

	}

	/** An exam with a coding task, a session, and invited students who each started an attempt (when the session is open). */
	public record Setup(School school, String examId, String sessionId, String codingItem, List<Person> students, List<String> attempts) {
	}

	protected School school;

	/** Stands in for the Runner Node: receives builds, workspace, run and grading commands. */
	protected String runnerQueue;

	@BeforeEach
	void anInstitutionAndAFakeRunner() throws Exception {
		// Capacity counts every institution's workspaces: start each test with none.
		jdbc.sql("delete from workspace_runs").update();
		jdbc.sql("delete from workspace_prewarms").update();
		jdbc.sql("delete from workspaces").update();
		runnerQueue = admin.declareQueue(new Queue("test-runner-" + UUID.randomUUID(), false, false, false));
		for (String key : List.of(Messaging.WORKSPACE, Messaging.RUN, Messaging.BUILD)) {
			admin.declareBinding(new Binding(runnerQueue, Binding.DestinationType.QUEUE, Messaging.COMMANDS, key, null));
		}
		school = newSchool();
	}

	@AfterEach
	void removeTheFakeRunner() {
		admin.deleteQueue(runnerQueue);
	}

	protected School newSchool() throws Exception {
		String id = institution();
		School created = new School(id, person(id, "teacher"));
		created.environmentId = idOf(mvc.perform(post("/api/environments").with(created.teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"Java\", \"template\": \"JAVA_MAVEN\", \"files\": {}}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		return created;
	}

	/** Builds the school's environment through the fake runner: the build succeeds and is recorded. */
	protected void build(School target) throws Exception {
		String build = idOf(mvc.perform(post("/api/environments/{id}/builds", target.environmentId).with(target.teacher.token()))
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
		target.image = IMAGE_PREFIX + target.environmentId + ":1";
		next(BuildEnvironment.class);
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new EnvironmentBuilt(UUID.fromString(build), target.id, true, target.image,
				IMAGE_PREFIX + target.environmentId + "@sha256:abc", List.of("code-server answers without network"), null));
		for (int i = 0; i < 50; i++) {
			String status = JsonPath.read(mvc.perform(get("/api/environments/{id}/builds/{b}", target.environmentId, build).with(target.teacher.token()))
				.andReturn().getResponse().getContentAsString(), "$.build.status");
			if ("SUCCEEDED".equals(status)) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("The build did not complete");
	}

	/** The next command of this type the runner receives (others before it are skipped). */
	protected <T> T next(Class<T> type) {
		Object command;
		do {
			command = rabbit.receiveAndConvert(runnerQueue, 10_000);
		}
		while (command != null && !type.isInstance(command));
		assertThat(command).as("a " + type.getSimpleName() + " for the runner").isNotNull();
		return type.cast(command);
	}

	/** The JSON of a coding task with ten hidden tests worth {@code points}. */
	protected static String coding(School target, int points) {
		return coding(target, points, "assertEquals(7, calculator.add(3, 4));");
	}

	protected static String coding(School target, int points, String hiddenBody) {
		String hidden = "class HiddenCalculatorTest { " + hiddenBody + " }";
		return """
				{"points": %d, "content": {"type": "CODING", "prompt": "Fix the Calculator", "environmentId": "%s",
				  "hiddenTests": {"%s": "%s"}, "solution": {"%s": "public class Calculator { public int add(int a, int b) { return a + b; } }"}}}
				""".formatted(points, target.environmentId, HIDDEN_TEST, hidden.replace("\"", "\\\""), SOLUTION);
	}

	/** Ten results: the first {@code passed} pass, the rest fail. */
	protected static List<TestResult> tests(int passed, int total) {
		List<TestResult> tests = new ArrayList<>();
		for (int i = 1; i <= total; i++) {
			tests.add(new TestResult("test" + i, "exam.HiddenCalculatorTest", i <= passed ? Status.PASSED : Status.FAILED,
					i <= passed ? null : "expected: <" + i + "> but was: <0>", 0.01));
		}
		return tests;
	}

	/** Checks the hidden tests against the solution through the fake runner: all of the {@code total} tests pass. */
	protected void passReferenceCheck(School owner, String examId, String itemId, int total) throws Exception {
		finishReferenceCheck(owner, examId, itemId, total, total);
	}

	protected void finishReferenceCheck(School owner, String examId, String itemId, int passed, int total) throws Exception {
		mvc.perform(post("/api/exams/{e}/items/{i}/reference-check", examId, itemId).with(owner.teacher.token())).andExpect(status().isAccepted());
		GradeCode command = next(GradeCode.class);
		assertThat(command.fromStarter()).isTrue();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(command.gradeId(), owner.id, Outcome.SUCCEEDED, tests(passed, total),
				"BUILD SUCCESS", clock.instant(), null));
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/exams/{e}/items/{i}/reference-check", examId, itemId).with(owner.teacher.token()))
				.andReturn().getResponse().getContentAsString();
			if ("GRADED".equals(JsonPath.read(body, "$.grading.status"))) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("The reference check was not recorded");
	}

	/** An open session (started a minute ago) with {@code students} candidates who started their attempts. */
	protected Setup codingExam(int minutes, int students) throws Exception {
		return codingExam(school, minutes, students, clock.instant().minus(Duration.ofMinutes(1)));
	}

	protected Setup codingExam(School owner, int minutes, int students, Instant startsAt) throws Exception {
		if (owner.image == null) {
			build(owner);
		}
		String examId = createExam(owner.teacher, minutes);
		String item = idOf(mvc.perform(post("/api/exams/{id}/items", examId).with(owner.teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content(coding(owner, 10))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		// A session of an exam with a coding task needs its hidden tests checked first.
		passReferenceCheck(owner, examId, item, 10);
		String sessionId = scheduleSession(owner.teacher, examId, startsAt, clock.instant().plus(Duration.ofDays(1)));
		List<Person> people = new ArrayList<>();
		List<String> attempts = new ArrayList<>();
		for (int i = 0; i < students; i++) {
			people.add(person(owner.id, "student"));
		}
		invite(owner.teacher, sessionId, people.stream().map(Person::email).toArray(String[]::new));
		if (!startsAt.isAfter(clock.instant())) {
			String code = accessCode(owner.teacher, sessionId);
			for (Person student : people) {
				attempts.add(idOf(mvc.perform(post("/api/sessions/{id}/attempts", sessionId).with(student.token())
						.contentType(MediaType.APPLICATION_JSON).content("{\"accessCode\": \"%s\"}".formatted(code)))
					.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()));
			}
		}
		return new Setup(owner, examId, sessionId, item, people, attempts);
	}

	protected ResultActions open(Person student, String attemptId) throws Exception {
		return mvc.perform(post("/api/attempts/{id}/workspace", attemptId).with(student.token()));
	}

	/** The next command the runner receives, which must be a ProvisionWorkspace. */
	protected UUID provisioned() {
		Object command = rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(command).isInstanceOf(ProvisionWorkspace.class);
		return ((ProvisionWorkspace) command).workspaceId();
	}

	/** Opens the workspace and plays the runner starting it. */
	protected UUID ready(Person student, String attemptId) throws Exception {
		open(student, attemptId).andExpect(status().isOk());
		UUID workspace = provisioned();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceReady(workspace, school.id));
		awaitWorkspace(student, attemptId, "READY");
		return workspace;
	}

	protected ResultActions awaitWorkspace(Person student, String attemptId, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andReturn().getResponse().getContentAsString();
			if (body.contains("\"status\":\"" + status + "\"")) {
				break;
			}
			Thread.sleep(100);
		}
		return mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andExpect(jsonPath("$.status").value(status));
	}

	protected String statusOf(UUID workspace) {
		return jdbc.sql("select status from workspaces where id = :id").param("id", workspace).query(String.class).single();
	}

}
