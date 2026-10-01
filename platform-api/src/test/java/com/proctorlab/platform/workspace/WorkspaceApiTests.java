package com.proctorlab.platform.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.EnvironmentBuilt;
import com.proctorlab.contracts.FreezeWorkspace;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.ProvisionWorkspace;
import com.proctorlab.contracts.RunCode;
import com.proctorlab.contracts.RunFinished;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.RunKind;
import com.proctorlab.contracts.RunStarted;
import com.proctorlab.contracts.SnapshotWorkspace;
import com.proctorlab.contracts.WorkspaceFailed;
import com.proctorlab.contracts.WorkspaceFrozen;
import com.proctorlab.contracts.WorkspaceReady;
import com.proctorlab.contracts.WorkspaceSnapshotted;
import com.proctorlab.platform.ApiTestSupport;

/**
 * Workspaces and runs. The Runner Node is played by the test: a queue receives the commands the API
 * sends, and the test publishes the events the runner would report.
 */
@TestPropertySource(properties = { "proctorlab.workspaces.capacity=5", "proctorlab.workspaces.run-queue-limit=3" })
class WorkspaceApiTests extends ApiTestSupport {

	private static final String IMAGE_PREFIX = "localhost:5000/proctorlab/env-";

	@Autowired
	RabbitTemplate rabbit;

	@Autowired
	AmqpAdmin admin;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	WorkspaceJobs jobs;

	@Autowired
	WorkspaceProperties properties;

	/** An institution with a teacher and an environment (built once a test asks for it). */
	private static final class School {

		final String id;

		final Person teacher;

		String environmentId;

		String image;

		School(String id, Person teacher) {
			this.id = id;
			this.teacher = teacher;
		}

	}

	/** An exam with a coding task, a session, and invited students who each started an attempt (when the session is open). */
	private record Setup(School school, String sessionId, String codingItem, List<Person> students, List<String> attempts) {
	}

	private School school;

	/** Stands in for the Runner Node: receives builds, workspace and run commands. */
	private String runnerQueue;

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

	@Test
	void aCodingTaskNeedsABuiltEnvironmentAndThereIsOnePerExam() throws Exception {
		Person teacher = school.teacher;
		String examId = createExam(teacher, 60);
		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON).content(coding(school, 10)))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Environment not ready"));

		build(school);
		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON).content(coding(school, 10)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.content.type").value("CODING"))
			// The image is pinned when a session is scheduled, never taken from the request.
			.andExpect(jsonPath("$.content.image").doesNotExist());
		mvc.perform(post("/api/exams/{id}/items", examId).with(teacher.token()).contentType(MediaType.APPLICATION_JSON).content(coding(school, 5)))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("One coding task per exam"));

		// Another institution's environment is not found.
		Person outsider = person(institution(), "teacher");
		String otherExam = createExam(outsider, 30);
		mvc.perform(post("/api/exams/{id}/items", otherExam).with(outsider.token()).contentType(MediaType.APPLICATION_JSON).content(coding(school, 1)))
			.andExpect(status().isConflict());

		// In use: the environment cannot be deleted.
		mvc.perform(delete("/api/environments/{id}", school.environmentId).with(teacher.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Environment in use"));
	}

	@Test
	void theCandidateSeesACodingQuestionAndSavesNoAnswerToIt() throws Exception {
		Setup exam = codingExam(60, 1);
		String attemptId = exam.attempts().get(0);
		Person student = exam.students().get(0);
		mvc.perform(get("/api/attempts/{id}", attemptId).with(student.token()))
			.andExpect(jsonPath("$.questions[0].kind").value("CODING"))
			.andExpect(jsonPath("$.questions[0].options").isEmpty())
			.andExpect(jsonPath("$.questions[0].prompt").value("Fix the Calculator"));
		mvc.perform(put("/api/attempts/{id}/answers/{item}", attemptId, exam.codingItem())
				.with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"selected\": []}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("No answer to save"));
	}

	@Test
	void openingAWorkspaceStartsAContainerAndGivesATokenForTheGateway() throws Exception {
		Setup exam = codingExam(60, 1);
		String attemptId = exam.attempts().get(0);
		Person student = exam.students().get(0);
		mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andExpect(status().isNotFound());

		String workspaceId = JsonPath.read(open(student, attemptId).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PROVISIONING")).andExpect(jsonPath("$.path").doesNotExist())
			.andReturn().getResponse().getContentAsString(), "$.id");
		ProvisionWorkspace command = (ProvisionWorkspace) rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(command).isNotNull();
		assertThat(command.workspaceId()).hasToString(workspaceId);
		assertThat(command.institutionId()).isEqualTo(school.id);
		assertThat(command.image()).isEqualTo(school.image);

		// Opening again changes nothing, and no token before the workspace is ready.
		open(student, attemptId).andExpect(jsonPath("$.id").value(workspaceId));
		mvc.perform(post("/api/attempts/{id}/workspace/token", attemptId).with(student.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Workspace not ready"));

		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceReady(UUID.fromString(workspaceId), school.id));
		awaitWorkspace(student, attemptId, "READY").andExpect(jsonPath("$.path").value("/workspaces/" + workspaceId + "/"));

		String body = mvc.perform(post("/api/attempts/{id}/workspace/token", attemptId).with(student.token()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		Jwt token = decoder().decode(JsonPath.read(body, "$.token"));
		assertThat(token.getClaimAsString("wid")).isEqualTo(workspaceId);
		assertThat(token.getClaimAsString("typ")).isEqualTo("workspace");
		assertThat(token.getSubject()).isNotBlank();
		assertThat(JsonPath.<String>read(body, "$.path")).isEqualTo("/workspaces/" + workspaceId + "/");
		// It expires with the attempt: the exam lasts 60 minutes, the token lifetime is longer.
		assertThat(token.getExpiresAt()).isBeforeOrEqualTo(clock.instant().plus(Duration.ofMinutes(60)));

		// Nobody else can open it.
		Person other = person(school.id, "student");
		mvc.perform(post("/api/attempts/{id}/workspace", attemptId).with(other.token())).andExpect(status().isNotFound());
		mvc.perform(post("/api/attempts/{id}/workspace/token", attemptId).with(other.token())).andExpect(status().isNotFound());
	}

	@Test
	void aPrewarmedWorkspaceIsGivenAtOnceWithoutStartingAnother() throws Exception {
		Setup exam = codingExam(60, 2);
		Person teacher = school.teacher;
		mvc.perform(get("/api/sessions/{id}/workspaces", exam.sessionId()).with(teacher.token()))
			.andExpect(jsonPath("$.coding").value(true)).andExpect(jsonPath("$.invited").value(2)).andExpect(jsonPath("$.warm").value(0));

		mvc.perform(post("/api/sessions/{id}/prewarm", exam.sessionId()).with(teacher.token()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.needed").value(2)).andExpect(jsonPath("$.created").value(2))
			.andExpect(jsonPath("$.capacity.limit").value(5)).andExpect(jsonPath("$.capacity.used").value(2));
		List<UUID> warm = List.of(provisioned(), provisioned());
		warm.forEach(id -> rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceReady(id, school.id)));
		awaitSession(exam.sessionId(), "$.warm", 2);

		// Repeating tops up nothing.
		mvc.perform(post("/api/sessions/{id}/prewarm", exam.sessionId()).with(teacher.token()))
			.andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.alreadyWarm").value(2));

		Person student = exam.students().get(0);
		String id = JsonPath.read(open(student, exam.attempts().get(0)).andExpect(jsonPath("$.status").value("READY"))
			.andReturn().getResponse().getContentAsString(), "$.id");
		assertThat(warm).extracting(UUID::toString).contains(id);
		assertThat(rabbit.receiveAndConvert(runnerQueue, 500)).as("no new container is started").isNull();
		mvc.perform(get("/api/sessions/{id}/workspaces", exam.sessionId()).with(teacher.token()))
			.andExpect(jsonPath("$.warm").value(1)).andExpect(jsonPath("$.inUse").value(1))
			.andExpect(jsonPath("$.capacity.used").value(2));
		// A warm workspace of another institution is never given away.
		School other = newSchool();
		Setup foreign = codingExam(other, 60, 1, clock.instant().minus(Duration.ofMinutes(1)));
		open(foreign.students().get(0), foreign.attempts().get(0)).andExpect(jsonPath("$.status").value("PROVISIONING"));
	}

	@Test
	void moreCandidatesThanWorkspacesCanExistAreRefusedWhenInvited() throws Exception {
		build(school);
		String examId = createExam(school.teacher, 60);
		mvc.perform(post("/api/exams/{id}/items", examId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON).content(coding(school, 10)))
			.andExpect(status().isCreated());
		String sessionId = scheduleSession(school.teacher, examId, clock.instant().plus(Duration.ofHours(1)), clock.instant().plus(Duration.ofHours(3)));
		// Five fit (the limit); the sixth does not, and nobody of that request is invited.
		invite(school.teacher, sessionId, "a1@proctorlab.test", "a2@proctorlab.test", "a3@proctorlab.test", "a4@proctorlab.test", "a5@proctorlab.test");
		mvc.perform(post("/api/sessions/{id}/candidates", sessionId).with(school.teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"emails\": [\"a6@proctorlab.test\"]}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Too many candidates for the workspaces"))
			.andExpect(jsonPath("$.detail", containsString("at most 5")));
		mvc.perform(get("/api/sessions/{id}", sessionId).with(school.teacher.token())).andExpect(jsonPath("$.candidates.length()").value(5));
		// A session whose exam has no coding task has no such limit.
		String plain = createExam(school.teacher, 30);
		addQuestion(school.teacher, plain, 1, "a");
		String big = scheduleSession(school.teacher, plain, clock.instant().plus(Duration.ofHours(1)), clock.instant().plus(Duration.ofHours(3)));
		invite(school.teacher, big, "b1@proctorlab.test", "b2@proctorlab.test", "b3@proctorlab.test", "b4@proctorlab.test", "b5@proctorlab.test", "b6@proctorlab.test");
	}

	@Test
	void workspacesInUseLimitWhatAnotherSessionCanStartAndWhatCandidatesCanOpen() throws Exception {
		Setup first = codingExam(60, 3);
		Setup second = codingExam(school, 60, 3, clock.instant().minus(Duration.ofMinutes(1)));
		// Three candidates of the first session are working: 3 of 5 workspaces are taken.
		for (int i = 0; i < 3; i++) {
			open(first.students().get(i), first.attempts().get(i)).andExpect(status().isOk());
		}
		mvc.perform(post("/api/sessions/{id}/prewarm", second.sessionId()).with(school.teacher.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Not enough capacity"))
			.andExpect(jsonPath("$.detail", containsString("needs 3 more workspaces but only 2 are free")));
		// Two more fit; the third candidate of the second session is told to try again.
		open(second.students().get(0), second.attempts().get(0)).andExpect(status().isOk());
		open(second.students().get(1), second.attempts().get(1)).andExpect(status().isOk());
		open(second.students().get(2), second.attempts().get(2)).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.title").value("No workspace available"));
		mvc.perform(get("/api/workspaces/capacity").with(school.teacher.token()))
			.andExpect(jsonPath("$.limit").value(5)).andExpect(jsonPath("$.used").value(5));
	}

	@Test
	void theUpcomingSessionIsPrewarmedByItself() throws Exception {
		// Starts in 10 minutes: inside the 15-minute lead time. The other starts in 3 hours.
		Setup soon = codingExam(school, 60, 3, clock.instant().plus(Duration.ofMinutes(10)));
		School other = newSchool();
		codingExam(other, 60, 2, clock.instant().plus(Duration.ofHours(3)));
		assertThat(jobs.prewarmUpcomingSessions()).isEqualTo(3);
		assertThat(provisioned()).isNotNull();
		mvc.perform(get("/api/sessions/{id}/workspaces", soon.sessionId()).with(school.teacher.token()))
			.andExpect(jsonPath("$.prewarmedAt").exists()).andExpect(jsonPath("$.provisioning").value(3));
		assertThat(jobs.prewarmUpcomingSessions()).as("only once").isZero();
	}

	@Test
	void runsShareThePoolOneAtATime() throws Exception {
		Setup exam = codingExam(60, 3);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Workspace not ready"));
		UUID workspace = ready(student, attemptId);

		String run = mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"TEST\"}"))
			.andExpect(status().isAccepted())
			.andExpect(header().string("Location", containsString("/api/attempts/" + attemptId + "/runs/")))
			.andExpect(jsonPath("$.status").value("QUEUED")).andReturn().getResponse().getContentAsString();
		UUID runId = UUID.fromString(JsonPath.read(run, "$.id"));
		RunCode command = (RunCode) rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(command.runId()).isEqualTo(runId);
		assertThat(command.workspaceId()).isEqualTo(workspace);
		assertThat(command.kind()).isEqualTo(RunKind.TEST);
		assertThat(command.image()).isEqualTo(school.image);
		assertThat(command.timeoutSeconds()).isEqualTo(60);

		// One run at a time per candidate.
		mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("A run is already in progress"));

		Instant started = clock.instant().plusSeconds(3);
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.RUN, new RunStarted(runId, school.id, started));
		awaitRun(student, attemptId, runId, "RUNNING");
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.RUN, new RunFinished(runId, school.id, Outcome.FAILED, 1,
				"Tests run: 1, Failures: 1\n", false, started.plusSeconds(4), null));
		awaitRun(student, attemptId, runId, "FAILED")
			.andExpect(jsonPath("$.output").value("Tests run: 1, Failures: 1\n"))
			.andExpect(jsonPath("$.run.exitCode").value(1))
			.andExpect(jsonPath("$.run.queuedMillis").value(3000))
			.andExpect(jsonPath("$.run.runMillis").value(4000));
		mvc.perform(get("/api/attempts/{id}/runs", attemptId).with(student.token()))
			.andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].kind").value("TEST"))
			.andExpect(jsonPath("$[0].output").doesNotExist());

		// A short pause between two runs, then the next one is accepted.
		mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isTooManyRequests());
		clock.advance(Duration.ofSeconds(10));
		mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isAccepted());

		// Another candidate cannot read this run.
		mvc.perform(get("/api/attempts/{id}/runs/{run}", attemptId, runId).with(exam.students().get(1).token())).andExpect(status().isNotFound());
	}

	@Test
	void aFullQueueIsRefusedInsteadOfGrowingWithoutLimit() throws Exception {
		Setup exam = codingExam(60, 5);
		for (int i = 0; i < 5; i++) {
			ready(exam.students().get(i), exam.attempts().get(i));
		}
		// The limit is 3 waiting runs.
		for (int i = 0; i < 3; i++) {
			mvc.perform(post("/api/attempts/{id}/runs", exam.attempts().get(i)).with(exam.students().get(i).token())
					.contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
				.andExpect(status().isAccepted());
		}
		mvc.perform(post("/api/attempts/{id}/runs", exam.attempts().get(3)).with(exam.students().get(3).token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.title").value("The run queue is full"));
	}

	@Test
	void everyRunOutcomeIsKept() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		ready(student, attemptId);
		Object[][] outcomes = { { Outcome.TIMED_OUT, null, "Stopped after 60 seconds." }, { Outcome.OUT_OF_MEMORY, 137, "Stopped: memory." },
				{ Outcome.ERROR, null, "The workspace is not running." }, { Outcome.SUCCEEDED, 0, null } };
		for (Object[] outcome : outcomes) {
			clock.advance(Duration.ofSeconds(10));
			UUID runId = UUID.fromString(JsonPath.read(mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token())
					.contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}")).andExpect(status().isAccepted())
				.andReturn().getResponse().getContentAsString(), "$.id"));
			// Finished without having been reported as started (the runner may skip it).
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.RUN, new RunFinished(runId, school.id, (Outcome) outcome[0], (Integer) outcome[1],
					"out", true, clock.instant(), (String) outcome[2]));
			ResultActions result = awaitRun(student, attemptId, runId, outcome[0].toString());
			result.andExpect(jsonPath("$.run.truncated").value(true));
			if (outcome[2] != null) {
				result.andExpect(jsonPath("$.run.error").value(outcome[2]));
			}
			// A repeated report changes nothing.
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.RUN, new RunFinished(runId, school.id, Outcome.SUCCEEDED, 0, "later", false, clock.instant(), null));
			Thread.sleep(200);
			awaitRun(student, attemptId, runId, outcome[0].toString());
		}
	}

	@Test
	void theWorkspaceIsSavedEveryFewMinutesAndFrozenAtTheDeadline() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		UUID workspace = ready(student, attemptId);

		assertThat(jobs.autosave()).as("too early").isZero();
		clock.advance(Duration.ofMinutes(6));
		assertThat(jobs.autosave()).isEqualTo(1);
		SnapshotWorkspace snapshot = (SnapshotWorkspace) rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(snapshot.workspaceId()).isEqualTo(workspace);
		assertThat(snapshot.key()).isEqualTo("workspaces/" + workspace + "/latest.tar.gz");
		assertThat(jobs.autosave()).as("not twice in the same interval").isZero();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceSnapshotted(workspace, school.id, snapshot.key(), 2048));
		for (int i = 0; i < 50 && !hasSnapshot(workspace); i++) {
			Thread.sleep(100);
		}
		assertThat(hasSnapshot(workspace)).isTrue();
		awaitWorkspace(student, attemptId, "READY").andExpect(jsonPath("$.lastSavedAt").exists());

		// Still running: nothing to freeze. The deadline passes: the server's clock freezes it.
		assertThat(jobs.freezeFinished()).isZero();
		clock.advance(Duration.ofMinutes(60));
		assertThat(jobs.autosave()).as("no autosave after the deadline").isZero();
		assertThat(jobs.freezeFinished()).isEqualTo(1);
		FreezeWorkspace freeze = (FreezeWorkspace) rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(freeze.workspaceId()).isEqualTo(workspace);
		assertThat(freeze.key()).isEqualTo("workspaces/" + workspace + "/final.tar.gz");
		assertThat(jobs.freezeFinished()).as("once").isZero();
		assertThat(statusOf(workspace)).isEqualTo("FREEZING");

		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceFrozen(workspace, school.id, freeze.key(), 4096));
		for (int i = 0; i < 50 && !"FROZEN".equals(statusOf(workspace)); i++) {
			Thread.sleep(100);
		}
		assertThat(statusOf(workspace)).isEqualTo("FROZEN");
		// Past the deadline: no token, no run.
		mvc.perform(post("/api/attempts/{id}/workspace/token", attemptId).with(student.token())).andExpect(status().isConflict());
		mvc.perform(post("/api/attempts/{id}/runs", attemptId).with(student.token()).contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}"))
			.andExpect(status().isConflict());
		mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andExpect(jsonPath("$.status").value("FROZEN"));
	}

	@Test
	void submittingFreezesTheWorkspaceRightAway() throws Exception {
		Setup exam = codingExam(60, 1);
		UUID workspace = ready(exam.students().get(0), exam.attempts().get(0));
		mvc.perform(post("/api/attempts/{id}/submit", exam.attempts().get(0)).with(exam.students().get(0).token())).andExpect(status().isOk());
		assertThat(jobs.freezeFinished()).isEqualTo(1);
		assertThat(rabbit.receiveAndConvert(runnerQueue, 10_000)).isInstanceOfSatisfying(FreezeWorkspace.class,
				freeze -> assertThat(freeze.workspaceId()).isEqualTo(workspace));
	}

	@Test
	void aFreezeThatFailsIsTriedAgainAndThenGivenUp() throws Exception {
		Setup exam = codingExam(60, 1);
		UUID workspace = ready(exam.students().get(0), exam.attempts().get(0));
		clock.advance(Duration.ofMinutes(61));
		for (int attempt = 1; attempt <= 5; attempt++) {
			assertThat(jobs.freezeFinished()).as("attempt " + attempt).isEqualTo(1);
			rabbit.receiveAndConvert(runnerQueue, 10_000);
			rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceFailed(workspace, school.id, "freeze", "object storage unreachable"));
			String expected = attempt < 5 ? "READY" : "FAILED";
			for (int i = 0; i < 50 && !expected.equals(statusOf(workspace)); i++) {
				Thread.sleep(100);
			}
			assertThat(statusOf(workspace)).isEqualTo(expected);
		}
		assertThat(jobs.freezeFinished()).isZero();
	}

	@Test
	void aWorkspaceThatFailsToStartCanBeStartedAgain() throws Exception {
		Setup exam = codingExam(60, 1);
		Person student = exam.students().get(0);
		String attemptId = exam.attempts().get(0);
		UUID first = UUID.fromString(JsonPath.read(open(student, attemptId).andReturn().getResponse().getContentAsString(), "$.id"));
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceFailed(first, school.id, "provision", "no such image"));
		awaitWorkspace(student, attemptId, "FAILED").andExpect(jsonPath("$.error").value("no such image"));
		open(student, attemptId).andExpect(jsonPath("$.status").value("PROVISIONING")).andExpect(jsonPath("$.id").value(not(first.toString())));
	}

	@Test
	void whatTheRunnerNeverAnsweredDoesNotStayPendingForEver() throws Exception {
		Setup exam = codingExam(60, 2);
		UUID started = UUID.fromString(JsonPath.read(open(exam.students().get(0), exam.attempts().get(0)).andReturn().getResponse().getContentAsString(), "$.id"));
		assertThat(provisioned()).isEqualTo(started);
		Person runner = exam.students().get(1);
		ready(runner, exam.attempts().get(1));
		UUID run = UUID.fromString(JsonPath.read(mvc.perform(post("/api/attempts/{id}/runs", exam.attempts().get(1)).with(runner.token())
				.contentType(MediaType.APPLICATION_JSON).content("{\"kind\": \"RUN\"}")).andReturn().getResponse().getContentAsString(), "$.id"));
		clock.advance(Duration.ofMinutes(4));
		jobs.expireStuck();
		assertThat(statusOf(started)).isEqualTo("FAILED");
		clock.advance(Duration.ofMinutes(8));
		jobs.expireStuck();
		awaitRun(runner, exam.attempts().get(1), run, "ERROR").andExpect(jsonPath("$.run.error", containsString("lost")));
	}

	@Test
	void unusedPrewarmedWorkspacesAreRemoved() throws Exception {
		Setup exam = codingExam(60, 1);
		mvc.perform(post("/api/sessions/{id}/prewarm", exam.sessionId()).with(school.teacher.token())).andExpect(status().isOk());
		UUID warm = provisioned();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceReady(warm, school.id));
		awaitSession(exam.sessionId(), "$.warm", 1);
		assertThat(jobs.releaseUnusedWarm()).isZero();
		clock.advance(Duration.ofDays(2));
		assertThat(jobs.releaseUnusedWarm()).isEqualTo(1);
		FreezeWorkspace removal = (FreezeWorkspace) rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(removal.workspaceId()).isEqualTo(warm);
		assertThat(removal.key()).as("nothing to archive").isNull();
	}

	// ── Helpers ──────────────────────────────────────────────────────────

	private School newSchool() throws Exception {
		String id = institution();
		School created = new School(id, person(id, "teacher"));
		created.environmentId = idOf(mvc.perform(post("/api/environments").with(created.teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"Java\", \"template\": \"JAVA_MAVEN\", \"files\": {}}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		return created;
	}

	/** Builds the school's environment through the fake runner: the build succeeds and is recorded. */
	private void build(School target) throws Exception {
		String build = idOf(mvc.perform(post("/api/environments/{id}/builds", target.environmentId).with(target.teacher.token()))
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
		target.image = IMAGE_PREFIX + target.environmentId + ":1";
		Object command;
		do {
			command = rabbit.receiveAndConvert(runnerQueue, 10_000);
		}
		while (command != null && !(command instanceof BuildEnvironment));
		assertThat(command).isNotNull();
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

	private static String coding(School target, int points) {
		return """
				{"points": %d, "content": {"type": "CODING", "prompt": "Fix the Calculator", "environmentId": "%s"}}
				""".formatted(points, target.environmentId);
	}

	/** An open session (started a minute ago) with {@code students} candidates who started their attempts. */
	private Setup codingExam(int minutes, int students) throws Exception {
		return codingExam(school, minutes, students, clock.instant().minus(Duration.ofMinutes(1)));
	}

	private Setup codingExam(School owner, int minutes, int students, Instant startsAt) throws Exception {
		if (owner.image == null) {
			build(owner);
		}
		String examId = createExam(owner.teacher, minutes);
		String item = idOf(mvc.perform(post("/api/exams/{id}/items", examId).with(owner.teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content(coding(owner, 10))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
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
		return new Setup(owner, sessionId, item, people, attempts);
	}

	private ResultActions open(Person student, String attemptId) throws Exception {
		return mvc.perform(post("/api/attempts/{id}/workspace", attemptId).with(student.token()));
	}

	/** The next command the runner receives, which must be a ProvisionWorkspace. */
	private UUID provisioned() {
		Object command = rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(command).isInstanceOf(ProvisionWorkspace.class);
		return ((ProvisionWorkspace) command).workspaceId();
	}

	/** Opens the workspace and plays the runner starting it. */
	private UUID ready(Person student, String attemptId) throws Exception {
		open(student, attemptId).andExpect(status().isOk());
		UUID workspace = provisioned();
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.WORKSPACE, new WorkspaceReady(workspace, school.id));
		awaitWorkspace(student, attemptId, "READY");
		return workspace;
	}

	private ResultActions awaitWorkspace(Person student, String attemptId, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andReturn().getResponse().getContentAsString();
			if (body.contains("\"status\":\"" + status + "\"")) {
				break;
			}
			Thread.sleep(100);
		}
		return mvc.perform(get("/api/attempts/{id}/workspace", attemptId).with(student.token())).andExpect(jsonPath("$.status").value(status));
	}

	private void awaitSession(String sessionId, String path, int value) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/sessions/{id}/workspaces", sessionId).with(school.teacher.token())).andReturn().getResponse().getContentAsString();
			if (Integer.valueOf(value).equals(JsonPath.read(body, path))) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError(path + " did not become " + value);
	}

	private ResultActions awaitRun(Person student, String attemptId, UUID runId, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/attempts/{id}/runs/{run}", attemptId, runId).with(student.token())).andReturn().getResponse().getContentAsString();
			if (status.equals(JsonPath.read(body, "$.run.status"))) {
				break;
			}
			Thread.sleep(100);
		}
		return mvc.perform(get("/api/attempts/{id}/runs/{run}", attemptId, runId).with(student.token())).andExpect(jsonPath("$.run.status").value(status));
	}

	private String statusOf(UUID workspace) {
		return jdbc.sql("select status from workspaces where id = :id").param("id", workspace).query(String.class).single();
	}

	private boolean hasSnapshot(UUID workspace) {
		return jdbc.sql("select snapshot_at is not null from workspaces where id = :id").param("id", workspace).query(Boolean.class).single();
	}

	private NimbusJwtDecoder decoder() {
		return NimbusJwtDecoder.withSecretKey(new SecretKeySpec(Base64.getDecoder().decode(properties.tokenSecret()), "HmacSHA256"))
			.macAlgorithm(MacAlgorithm.HS256).build();
	}

}
