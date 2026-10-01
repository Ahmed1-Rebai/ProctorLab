package com.proctorlab.platform.grading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.contracts.FreezeWorkspace;
import com.proctorlab.contracts.GradeCode;
import com.proctorlab.contracts.GradeFinished;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.WorkspaceFrozen;
import com.proctorlab.platform.CodingTestSupport;
import com.proctorlab.platform.workspace.WorkspaceJobs;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** Grading with the teacher's hidden tests. The Runner Node is played by the test (see CodingTestSupport). */
class GradingApiTests extends CodingTestSupport {

	@Autowired
	WorkspaceJobs workspaceJobs;

	@Autowired
	GradingJobs gradingJobs;

	@Autowired
	S3Client s3;

	@Value("${proctorlab.storage.bucket}")
	String bucket;

	@Test
	void hiddenTestsAreRequiredAndTheirPathsMustStayInsideTheProject() throws Exception {
		build(school);
		String examId = createExam(school.teacher, 60);
		String noTests = """
				{"points": 5, "content": {"type": "CODING", "prompt": "Code", "environmentId": "%s", "hiddenTests": {}, "solution": {}}}
				""".formatted(school.environmentId);
		mvc.perform(post("/api/exams/{id}/items", examId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON).content(noTests))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[*].field").value(org.hamcrest.Matchers.hasItem("content.hiddenTests")));
		for (String path : List.of("../outside.java", "/etc/passwd", "a/../../b", "with space.java", "back\\\\slash")) {
			String body = """
					{"points": 5, "content": {"type": "CODING", "prompt": "Code", "environmentId": "%s", "hiddenTests": {"%s": "x"}, "solution": {}}}
					""".formatted(school.environmentId, path);
			mvc.perform(post("/api/exams/{id}/items", examId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());
		}
	}

	@Test
	void aSessionNeedsHiddenTestsThatPassAgainstTheSolution() throws Exception {
		build(school);
		String examId = createExam(school.teacher, 60);
		String item = idOf(mvc.perform(post("/api/exams/{id}/items", examId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content(coding(school, 10))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		var now = clock.instant();
		String window = "{\"startsAt\": \"%s\", \"endsAt\": \"%s\"}".formatted(now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofHours(3)));
		java.util.function.Supplier<org.springframework.test.web.servlet.ResultActions> schedule = () -> {
			try {
				return mvc.perform(post("/api/exams/{id}/sessions", examId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON).content(window));
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		};

		mvc.perform(get("/api/exams/{e}/items/{i}/reference-check", examId, item).with(school.teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.current").value(false)).andExpect(jsonPath("$.grading").doesNotExist());
		{
			schedule.get().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Check the hidden tests first"));

			// The check runs the tests against the solution, from the starter project, in the pool.
			mvc.perform(post("/api/exams/{e}/items/{i}/reference-check", examId, item).with(school.teacher.token()))
				.andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("QUEUED")).andExpect(jsonPath("$.kind").value("REFERENCE"));
			GradeCode command = next(GradeCode.class);
			assertThat(command.fromStarter()).isTrue();
			assertThat(command.archiveKey()).isNull();
			assertThat(command.image()).isEqualTo(school.image);
			assertThat(command.hiddenTests()).containsOnlyKeys(HIDDEN_TEST);
			assertThat(command.solution()).containsOnlyKeys(SOLUTION);
			schedule.get().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("The check is still running"));

			// 7 of 10 pass: the tests (or the solution) are wrong.
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(command.gradeId(), school.id, Outcome.SUCCEEDED, tests(7, 10), "log", clock.instant(), null));
			awaitReferenceCheck(examId, item, "GRADED");
			mvc.perform(get("/api/exams/{e}/items/{i}/reference-check", examId, item).with(school.teacher.token()))
				.andExpect(jsonPath("$.current").value(true)).andExpect(jsonPath("$.grading.passed").value(7)).andExpect(jsonPath("$.grading.total").value(10))
				.andExpect(jsonPath("$.grading.tests.length()").value(10)).andExpect(jsonPath("$.grading.tests[7].status").value("FAILED"))
				.andExpect(jsonPath("$.grading.tests[7].message").value(containsString("expected")));
			schedule.get().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("The hidden tests fail against your solution"))
				.andExpect(jsonPath("$.detail", containsString("Only 7 of 10")));

			// Checked again with every test passing: the session can be scheduled.
			passReferenceCheck(school, examId, item, 10);
			schedule.get().andExpect(status().isCreated());

			// Changing a hidden test makes the check stale.
			mvc.perform(put("/api/exams/{e}/items/{i}", examId, item).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON)
					.content(coding(school, 10, "assertEquals(8, calculator.add(4, 4));")))
				.andExpect(status().isOk());
			mvc.perform(get("/api/exams/{e}/items/{i}/reference-check", examId, item).with(school.teacher.token()))
				.andExpect(jsonPath("$.current").value(false)).andExpect(jsonPath("$.grading.passed").value(10));
			schedule.get().andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("The hidden tests changed"));
		}
		assertThat(jdbc.sql("select count(*) from exam_sessions where exam_id = :id").param("id", UUID.fromString(examId)).query(Integer.class).single())
			.as("only the session of the passing check exists").isEqualTo(1);
		// A solution is needed to check anything.
		String noSolution = """
				{"points": 5, "content": {"type": "CODING", "prompt": "Code", "environmentId": "%s", "hiddenTests": {"T.java": "x"}, "solution": {}}}
				""".formatted(school.environmentId);
		String other = createExam(school.teacher, 30);
		String otherItem = idOf(mvc.perform(post("/api/exams/{id}/items", other).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON).content(noSolution))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		mvc.perform(post("/api/exams/{e}/items/{i}/reference-check", other, otherItem).with(school.teacher.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("No reference solution"));
	}

	@Test
	void anExamIsGradedRightAfterTheDeadlineWithTheShareOfHiddenTestsPassed() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		List<UUID> workspaces = openAll(exam);

		// The deadline passes: the workspace is frozen, and its archive is graded.
		GradeCode grade = endExam(exam, workspaces).get(0);
		assertThat(grade.archiveKey()).isEqualTo("workspaces/" + workspaces.get(0) + "/final.tar.gz");
		assertThat(grade.fromStarter()).isFalse();
		assertThat(grade.image()).isEqualTo(school.image);
		assertThat(grade.hiddenTests()).containsOnlyKeys(HIDDEN_TEST);
		assertThat(grade.solution()).as("the candidate's sandbox never gets the solution").isEmpty();

		// Until the result comes, the score is not shown.
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.status").value("SUBMITTED")).andExpect(jsonPath("$.gradingPending").value(true)).andExpect(jsonPath("$.score").doesNotExist());
		mvc.perform(get("/api/my/sessions").with(student.token())).andExpect(jsonPath("$[0].gradingPending").value(true)).andExpect(jsonPath("$[0].score").doesNotExist());

		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, Outcome.SUCCEEDED, tests(8, 10), "BUILD FAILURE", clock.instant(), null));
		awaitAttemptScore(student, attemptId, "$.score", 8.0);
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.gradingPending").value(false)).andExpect(jsonPath("$.maxScore").value(10.0))
			.andExpect(content().string(not(containsString("HiddenCalculatorTest"))));
		mvc.perform(get("/api/my/sessions").with(student.token())).andExpect(jsonPath("$[0].score").value(8.0)).andExpect(jsonPath("$[0].gradingPending").value(false));
		mvc.perform(get("/api/sessions/{id}/results", exam.sessionId()).with(school.teacher.token()))
			.andExpect(jsonPath("$[0].codingPoints").value(8.0)).andExpect(jsonPath("$[0].score").value(8.0)).andExpect(jsonPath("$[0].gradingPending").value(false));

		// What the teacher sees: 8 of 10 hidden tests, the failing ones with their message.
		mvc.perform(get("/api/attempts/{id}/review", attemptId).with(school.teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.email").value(student.email())).andExpect(jsonPath("$.score").value(8.0))
			.andExpect(jsonPath("$.grading.kind").value("ATTEMPT")).andExpect(jsonPath("$.grading.status").value("GRADED"))
			.andExpect(jsonPath("$.grading.passed").value(8)).andExpect(jsonPath("$.grading.total").value(10)).andExpect(jsonPath("$.grading.points").value(8.0))
			.andExpect(jsonPath("$.grading.tests[8].name").value("test9")).andExpect(jsonPath("$.grading.tests[8].status").value("FAILED"))
			.andExpect(jsonPath("$.grading.tests[9].message").value(containsString("expected: <10>")))
			.andExpect(jsonPath("$.filesAvailable").value(false));

		// The same report twice (RabbitMQ may deliver twice) changes nothing.
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, Outcome.SUCCEEDED, tests(1, 10), "", clock.instant(), null));
		Thread.sleep(300);
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token())).andExpect(jsonPath("$.score").value(8.0));
	}

	@Test
	void aProjectThatDoesNotBuildOrATestThatHangsScoresZeroWithEveryTestFailed() throws Exception {
		Setup exam = codingExam(60, 2);
		List<GradeCode> grades = endExam(exam, openAll(exam));
		for (int i = 0; i < 2; i++) {
			GradeCode grade = grades.get(i);
			// No report at all (a compile error), or the sandbox stopped the tests.
			Outcome outcome = i == 0 ? Outcome.SUCCEEDED : Outcome.TIMED_OUT;
			String error = i == 0 ? null : "Stopped after 180 seconds.";
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, outcome, List.of(), "COMPILATION ERROR", clock.instant(), error));
			awaitAttemptScore(exam.students().get(i), exam.attempts().get(i), "$.gradingPending", false);
			mvc.perform(get("/api/attempts/{id}", exam.attempts().get(i)).with(exam.students().get(i).token())).andExpect(jsonPath("$.score").value(0.0));
			mvc.perform(get("/api/attempts/{id}/review", exam.attempts().get(i)).with(school.teacher.token()))
				.andExpect(jsonPath("$.grading.status").value("GRADED")).andExpect(jsonPath("$.grading.passed").value(0)).andExpect(jsonPath("$.grading.total").value(10))
				.andExpect(jsonPath("$.grading.tests.length()").value(10)).andExpect(jsonPath("$.grading.tests[0].status").value("FAILED"))
				.andExpect(jsonPath("$.grading.tests[0].message").value(i == 0 ? "The project did not build, or the test did not run." : "Stopped after 180 seconds."))
				.andExpect(jsonPath("$.grading.log").value("COMPILATION ERROR"));
		}
	}

	@Test
	void aRunnerFailureLeavesTheWorkToBeGradedAgain() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		GradeCode grade = endExam(exam, openAll(exam)).get(0);
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, Outcome.ERROR, List.of(), "", clock.instant(), "The object storage is down."));
		awaitGrading(attemptId, "ERROR");
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token())).andExpect(jsonPath("$.gradingPending").value(true));
		mvc.perform(get("/api/attempts/{id}/review", attemptId).with(school.teacher.token()))
			.andExpect(jsonPath("$.grading.status").value("ERROR")).andExpect(jsonPath("$.grading.error").value("The object storage is down."));

		// The teacher asks again.
		mvc.perform(post("/api/attempts/{id}/rejudge", attemptId).with(school.teacher.token()))
			.andExpect(status().isAccepted()).andExpect(jsonPath("$.queued").value(1));
		GradeCode again = next(GradeCode.class);
		assertThat(again.gradeId()).isNotEqualTo(grade.gradeId());
		assertThat(again.archiveKey()).isEqualTo(grade.archiveKey());
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(again.gradeId(), school.id, Outcome.SUCCEEDED, tests(10, 10), "", clock.instant(), null));
		awaitAttemptScore(student, attemptId, "$.score", 10.0);
		// The first report, late, does not undo the newer grading.
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, Outcome.SUCCEEDED, tests(0, 10), "", clock.instant(), null));
		Thread.sleep(300);
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token())).andExpect(jsonPath("$.score").value(10.0));
	}

	@Test
	void aCandidateWhoNeverOpenedAWorkspaceScoresZeroWithoutRunningAnything() throws Exception {
		Setup exam = codingExam(60, 1);
		gradingJobs.gradeUngraded();
		assertThat(gradings(exam.attempts().get(0))).as("the exam is not over: nothing to grade").isZero();
		clock.advance(Duration.ofMinutes(61));
		gradingJobs.gradeUngraded();
		gradingJobs.gradeUngraded();
		assertThat(gradings(exam.attempts().get(0))).as("graded once").isEqualTo(1);
		mvc.perform(get("/api/attempts/{id}/review", exam.attempts().get(0)).with(school.teacher.token()))
			.andExpect(jsonPath("$.grading.status").value("GRADED")).andExpect(jsonPath("$.grading.points").value(0.0)).andExpect(jsonPath("$.grading.total").value(10))
			.andExpect(jsonPath("$.grading.log").value("The candidate never opened the workspace."));
		mvc.perform(get("/api/attempts/{id}", exam.attempts().get(0)).with(exam.students().get(0).token()))
			.andExpect(jsonPath("$.score").value(0.0)).andExpect(jsonPath("$.gradingPending").value(false));
		assertThat(rabbit.receiveAndConvert(runnerQueue, 300)).as("nothing was sent to the runner").isNull();
	}

	@Test
	void aRejudgeGradesEveryoneAgainWithTheFixedHiddenTests() throws Exception {
		Setup exam = codingExam(60, 2);
		List<GradeCode> grades = endExam(exam, openAll(exam));
		for (int i = 0; i < 2; i++) {
			report(grades.get(i), 8, 10);
			awaitAttemptScore(exam.students().get(i), exam.attempts().get(i), "$.score", 8.0);
		}

		// A hidden test was wrong: the teacher fixes it. The session still has the old tests until a rejudge.
		String fixed = "assertEquals(9, calculator.add(4, 5));";
		mvc.perform(put("/api/exams/{e}/items/{i}", exam.examId(), exam.codingItem()).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON)
			.content(coding(school, 10, fixed))).andExpect(status().isOk());
		mvc.perform(post("/api/sessions/{id}/rejudge", exam.sessionId()).with(school.teacher.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("The hidden tests changed"));
		mvc.perform(get("/api/attempts/{id}", exam.attempts().get(0)).with(exam.students().get(0).token())).andExpect(jsonPath("$.score").value(8.0));
		passReferenceCheck(school, exam.examId(), exam.codingItem(), 10);

		mvc.perform(post("/api/sessions/{id}/rejudge", exam.sessionId()).with(school.teacher.token()))
			.andExpect(status().isAccepted()).andExpect(jsonPath("$.queued").value(2));
		for (int i = 0; i < 2; i++) {
			GradeCode again = next(GradeCode.class);
			assertThat(again.hiddenTests().get(HIDDEN_TEST)).as("the fixed test").contains(fixed);
			assertThat(again.archiveKey()).startsWith("workspaces/");
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(again.gradeId(), school.id, Outcome.SUCCEEDED, tests(10, 10), "", clock.instant(), null));
		}
		awaitAttemptScore(exam.students().get(0), exam.attempts().get(0), "$.score", 10.0);
		awaitAttemptScore(exam.students().get(1), exam.attempts().get(1), "$.score", 10.0);
		mvc.perform(get("/api/sessions/{id}/gradebook", exam.sessionId()).with(school.teacher.token()))
			.andExpect(jsonPath("$.average").value(10.0)).andExpect(jsonPath("$.graded").value(2)).andExpect(jsonPath("$.pending").value(0));
	}

	@Test
	void teachersReviewTheCandidatesFilesAgainstTheStarterProject() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		UUID workspace = ready(student, attemptId);
		clock.advance(Duration.ofMinutes(61));
		workspaceJobs.freezeFinished();
		FreezeWorkspace freeze = next(FreezeWorkspace.class);
		assertThat(freeze.workspaceId()).isEqualTo(workspace);

		String starterPom = new ClassPathResource("environments/java-maven/workspace/pom.xml").getContentAsString(StandardCharsets.UTF_8);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new GZIPOutputStream(bytes))) {
			add(tar, "workspace/pom.xml", starterPom.getBytes(StandardCharsets.UTF_8));
			add(tar, "workspace/src/main/java/exam/Calculator.java", "package exam;\npublic class Calculator { public int add(int a, int b) { return a - b; } }\n".getBytes(StandardCharsets.UTF_8));
			add(tar, "workspace/notes.txt", "my notes".getBytes(StandardCharsets.UTF_8));
			add(tar, "workspace/target/classes/exam/Calculator.class", new byte[] { (byte) 0xCA, (byte) 0xFE, 0, 1 });
			add(tar, "workspace/logo.png", new byte[] { (byte) 0x89, 'P', 'N', 'G', 0, 1, 2 });
			add(tar, "workspace/.git/config", "[core]".getBytes(StandardCharsets.UTF_8));
		}
		s3.putObject(request -> request.bucket(bucket).key(freeze.key()), RequestBody.fromBytes(bytes.toByteArray()));
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceFrozen(workspace, school.id, freeze.key(), bytes.size()));
		next(GradeCode.class);

		String body = mvc.perform(get("/api/attempts/{id}/review", attemptId).with(school.teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.filesAvailable").value(true))
			.andExpect(content().string(not(containsString("HiddenCalculatorTest")))).andReturn().getResponse().getContentAsString();
		// Changed files first; generated files, binaries and the .git folder are left out.
		assertThat(JsonPath.<List<String>>read(body, "$.files[*].path")).containsExactly("notes.txt", "src/main/java/exam/Calculator.java",
				"src/main/java/exam/Main.java", "src/test/java/exam/CalculatorTest.java", "pom.xml");
		assertThat(JsonPath.<List<String>>read(body, "$.files[*].change")).containsExactly("ADDED", "MODIFIED", "DELETED", "DELETED", "UNCHANGED");
		assertThat(JsonPath.<String>read(body, "$.files[1].content")).contains("return a - b;");
		assertThat(JsonPath.<String>read(body, "$.files[1].starter")).contains("return a + b;");
		assertThat(JsonPath.<String>read(body, "$.files[0].starter")).isNull();
	}

	@Test
	void theGradebookListsEveryCandidateAndWritesCsv() throws Exception {
		Setup exam = codingExam(60, 2);
		// One more invited candidate never started.
		String absent = "absent-" + UUID.randomUUID() + "@proctorlab.test";
		invite(school.teacher, exam.sessionId(), absent);
		List<GradeCode> grades = endExam(exam, openAll(exam));
		report(grades.get(0), 8, 10);
		awaitAttemptScore(exam.students().get(0), exam.attempts().get(0), "$.score", 8.0); // the second one's grading is still waiting

		String json = mvc.perform(get("/api/sessions/{id}/gradebook", exam.sessionId()).with(school.teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.rows.length()").value(3)).andExpect(jsonPath("$.graded").value(1)).andExpect(jsonPath("$.pending").value(1))
			.andExpect(jsonPath("$.average").value(8.0)).andReturn().getResponse().getContentAsString();
		String firstEmail = exam.students().get(0).email();
		assertThat(JsonPath.<List<Integer>>read(json, "$.rows[?(@.email == '" + firstEmail + "')].testsPassed")).containsExactly(8);
		assertThat(JsonPath.<List<Double>>read(json, "$.rows[?(@.email == '" + firstEmail + "')].codingPoints")).containsExactly(8.0);
		assertThat(JsonPath.<List<String>>read(json, "$.rows[?(@.email == '" + exam.students().get(1).email() + "')].grading")).containsExactly("QUEUED");
		assertThat(JsonPath.<List<String>>read(json, "$.rows[?(@.email == '" + absent + "')].status")).containsExactly("NOT_STARTED");

		String csv = mvc.perform(get("/api/sessions/{id}/gradebook", exam.sessionId()).with(school.teacher.token()).accept("text/csv"))
			.andExpect(status().isOk()).andExpect(header().string("Content-Type", containsString("text/csv")))
			.andExpect(header().string("Content-Disposition", containsString("gradebook-" + exam.sessionId()))).andReturn().getResponse().getContentAsString();
		assertThat(csv.lines().toList()).hasSize(4);
		assertThat(csv.lines().findFirst().orElseThrow()).startsWith("email,name,status,submitted_at,auto_submitted,choice_points,coding_points,score,max_score,tests_passed,tests_total,grading");
		assertThat(csv.lines().filter(line -> line.startsWith(firstEmail)).findFirst().orElseThrow()).contains(",SUBMITTED,").contains(",0.00,8.00,8.00,10.00,8,10,GRADED");
	}

	@Test
	void onlyTeachersGradeAndOnlyInTheirInstitution() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		Person outsider = person(institution(), "teacher");
		for (var request : List.of(post("/api/attempts/{id}/rejudge", attemptId), get("/api/attempts/{id}/review", attemptId))) {
			mvc.perform(request.with(student.token())).andExpect(status().isForbidden());
			mvc.perform(request.with(person(school.id, "proctor").token())).andExpect(status().isForbidden());
			mvc.perform(request.with(outsider.token())).andExpect(status().isNotFound());
		}
		mvc.perform(post("/api/sessions/{id}/rejudge", exam.sessionId()).with(student.token())).andExpect(status().isForbidden());
		mvc.perform(post("/api/sessions/{id}/rejudge", exam.sessionId()).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/sessions/{id}/gradebook", exam.sessionId()).with(student.token())).andExpect(status().isForbidden());
		mvc.perform(get("/api/sessions/{id}/gradebook", exam.sessionId()).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(post("/api/exams/{e}/items/{i}/reference-check", exam.examId(), exam.codingItem()).with(student.token())).andExpect(status().isForbidden());
		mvc.perform(post("/api/exams/{e}/items/{i}/reference-check", exam.examId(), exam.codingItem()).with(outsider.token())).andExpect(status().isNotFound());
		// The candidate's own view of the exam never carries the hidden tests or the solution.
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(content().string(not(containsString("hiddenTests")))).andExpect(content().string(not(containsString("solution"))))
			.andExpect(content().string(not(containsString("HiddenCalculatorTest"))));
	}

	// ── Helpers ──────────────────────────────────────────────────────────

	/** Opens the workspace of every candidate of the exam (while it is running). */
	private List<UUID> openAll(Setup exam) throws Exception {
		List<UUID> workspaces = new java.util.ArrayList<>();
		for (int i = 0; i < exam.students().size(); i++) {
			workspaces.add(ready(exam.students().get(i), exam.attempts().get(i)));
		}
		return workspaces;
	}

	/**
	 * The deadline passes: the workspaces freeze, the runner stores their archives, and each candidate's work is sent to
	 * be graded. Returns the grading command of each candidate (by position).
	 */
	private List<GradeCode> endExam(Setup exam, List<UUID> workspaces) throws Exception {
		clock.advance(Duration.ofMinutes(61));
		assertThat(workspaceJobs.freezeFinished()).isEqualTo(workspaces.size());
		java.util.Map<UUID, String> keys = new java.util.HashMap<>();
		for (int i = 0; i < workspaces.size(); i++) {
			FreezeWorkspace freeze = next(FreezeWorkspace.class);
			keys.put(freeze.workspaceId(), freeze.key());
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceFrozen(freeze.workspaceId(), school.id, freeze.key(), 4096));
		}
		java.util.Map<String, GradeCode> byKey = new java.util.HashMap<>();
		for (int i = 0; i < workspaces.size(); i++) {
			GradeCode grade = next(GradeCode.class);
			byKey.put(grade.archiveKey(), grade);
		}
		return workspaces.stream().map(workspace -> byKey.get(keys.get(workspace))).toList();
	}

	private void report(GradeCode grade, int passed, int total) {
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.GRADE, new GradeFinished(grade.gradeId(), school.id, Outcome.SUCCEEDED, tests(passed, total), "", clock.instant(), null));
	}

	private int gradings(String attemptId) {
		return jdbc.sql("select count(*) from gradings where attempt_id = :id").param("id", UUID.fromString(attemptId)).query(Integer.class).single();
	}

	private void awaitReferenceCheck(String examId, String item, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/exams/{e}/items/{i}/reference-check", examId, item).with(school.teacher.token())).andReturn().getResponse().getContentAsString();
			if (status.equals(JsonPath.read(body, "$.grading.status"))) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("The reference check did not become " + status);
	}

	private void awaitGrading(String attemptId, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/attempts/{id}/review", attemptId).with(school.teacher.token())).andReturn().getResponse().getContentAsString();
			if (status.equals(JsonPath.read(body, "$.grading.status"))) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("The grading did not become " + status);
	}

	private void awaitAttemptScore(Person student, String attemptId, String path, Object expected) throws Exception {
		for (int i = 0; i < 60; i++) {
			String body = mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token())).andReturn().getResponse().getContentAsString();
			Object value = JsonPath.parse(body).read(path);
			if (expected.equals(value)) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError(path + " did not become " + expected);
	}

	private static void add(TarArchiveOutputStream tar, String name, byte[] content) throws Exception {
		TarArchiveEntry entry = new TarArchiveEntry(name);
		entry.setSize(content.length);
		tar.putArchiveEntry(entry);
		tar.write(content);
		tar.closeArchiveEntry();
	}

}
