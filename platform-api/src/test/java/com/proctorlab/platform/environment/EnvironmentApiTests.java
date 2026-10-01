package com.proctorlab.platform.environment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.BuildLog;
import com.proctorlab.contracts.EnvironmentBuilt;
import com.proctorlab.contracts.Messaging;
import com.proctorlab.contracts.Template;
import com.proctorlab.platform.ApiTestSupport;

class EnvironmentApiTests extends ApiTestSupport {

	private static final String POM = "<project><!-- the teacher's pom.xml --></project>";

	@Autowired
	RabbitTemplate rabbit;

	@Autowired
	AmqpAdmin admin;

	@Autowired
	JdbcClient jdbc;

	private String school;

	private Person teacher;

	/** Stands in for the Runner Node: a queue that receives the build commands. */
	private String runnerQueue;

	@BeforeEach
	void teacherAndRunner() {
		school = institution();
		teacher = person(school, "teacher");
		runnerQueue = admin.declareQueue(new Queue("test-runner-" + UUID.randomUUID(), false, true, true));
		admin.declareBinding(new Binding(runnerQueue, Binding.DestinationType.QUEUE, Messaging.COMMANDS, Messaging.BUILD, null));
	}

	@Test
	void templatesComeWithTheFilesATeacherMayReplace() throws Exception {
		mvc.perform(get("/api/environments/templates").with(teacher.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(4))
			.andExpect(jsonPath("$[?(@.template == 'JAVA_MAVEN')].editableFiles['pom.xml']").value(org.hamcrest.Matchers.hasItem(containsString("junit-bom"))))
			.andExpect(jsonPath("$[?(@.template == 'CPP')].label").value("C and C++"));
	}

	@Test
	void aBuildIsSentToTheRunnerThroughTheOutbox() throws Exception {
		String id = create("Spring Boot API", "JAVA_MAVEN", "{\"pom.xml\": \"%s\"}".formatted(POM.replace("\"", "\\\"")));
		String build = mvc.perform(post("/api/environments/{id}/builds", id).with(teacher.token()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.number").value(1))
			.andExpect(jsonPath("$.status").value("QUEUED"))
			.andReturn().getResponse().getContentAsString();
		String buildId = JsonPath.read(build, "$.id");

		Object received = rabbit.receiveAndConvert(runnerQueue, 10_000);
		assertThat(received).isInstanceOf(BuildEnvironment.class);
		BuildEnvironment command = (BuildEnvironment) received;
		assertThat(command.buildId()).hasToString(buildId);
		assertThat(command.institutionId()).isEqualTo(school);
		assertThat(command.template()).isEqualTo(Template.JAVA_MAVEN);
		assertThat(command.files()).containsEntry("pom.xml", POM);
		assertThat(command.image()).isEqualTo("proctorlab/env-" + id + ":1");
		assertThat(outboxCompleted(buildId)).as("the outbox entry is completed once sent").isTrue();

		mvc.perform(post("/api/environments/{id}/builds", id).with(teacher.token()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Build in progress"));
	}

	@Test
	void theRunnersReportsFollowTheBuild() throws Exception {
		String id = create("Python basics", "PYTHON", "{}");
		String buildId = JsonPath.read(mvc.perform(post("/api/environments/{id}/builds", id).with(teacher.token()))
			.andReturn().getResponse().getContentAsString(), "$.id");
		UUID build = UUID.fromString(buildId);

		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new BuildLog(build, school, List.of("Step 1/9 : FROM codercom/code-server", "Step 2/9 : USER root")));
		awaitBuild(id, buildId, "RUNNING").andExpect(jsonPath("$.log", containsString("Step 2/9 : USER root")));

		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new EnvironmentBuilt(build, school, true,
				"localhost:5000/proctorlab/env-" + id + ":1", "localhost:5000/proctorlab/env-" + id + "@sha256:abc",
				List.of("code-server answers without network"), null));
		awaitBuild(id, buildId, "SUCCEEDED")
			.andExpect(jsonPath("$.build.image").value("localhost:5000/proctorlab/env-" + id + ":1"))
			.andExpect(jsonPath("$.build.checks[0]").value("code-server answers without network"))
			.andExpect(jsonPath("$.build.finishedAt").exists());
		mvc.perform(get("/api/environments").with(teacher.token()))
			.andExpect(jsonPath("$[?(@.id == '%s')].latestBuild.status".formatted(id)).value("SUCCEEDED"));

		// Another build is possible; this one fails.
		String second = JsonPath.read(mvc.perform(post("/api/environments/{id}/builds", id).with(teacher.token()))
			.andExpect(jsonPath("$.number").value(2)).andReturn().getResponse().getContentAsString(), "$.id");
		rabbit.convertAndSend(Messaging.EVENTS, Messaging.BUILD, new EnvironmentBuilt(UUID.fromString(second), school, false, null, null,
				List.of(), "The starter project does not build or test offline"));
		awaitBuild(id, second, "FAILED").andExpect(jsonPath("$.build.error").value("The starter project does not build or test offline"));
	}

	@Test
	void onlyTheTemplatesEditableFilesAreAccepted() throws Exception {
		mvc.perform(post("/api/environments").with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"C\", \"template\": \"CPP\", \"files\": {\"Dockerfile\": \"FROM scratch\"}}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail", containsString("Dockerfile")));
		String id = create("Java", "JAVA_MAVEN", "{}");
		mvc.perform(put("/api/environments/{id}", id).with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"Java\", \"template\": \"JAVA_MAVEN\", \"files\": {\"requirements.txt\": \"x\"}}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void environmentsBelongToTheirInstitutionAndItsTeachers() throws Exception {
		String id = create("Private", "NODE", "{}");
		Person outsider = person(institution(), "teacher");
		mvc.perform(get("/api/environments/{id}", id).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(post("/api/environments/{id}/builds", id).with(outsider.token())).andExpect(status().isNotFound());
		mvc.perform(get("/api/environments").with(outsider.token())).andExpect(jsonPath("$[?(@.id == '%s')]".formatted(id)).isEmpty());
		mvc.perform(get("/api/environments").with(person(school, "student").token())).andExpect(status().isForbidden());
		mvc.perform(get("/api/environments").with(person(school, "proctor").token())).andExpect(status().isForbidden());
	}

	private String create(String name, String template, String files) throws Exception {
		return JsonPath.read(mvc.perform(post("/api/environments").with(teacher.token()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\": \"%s\", \"template\": \"%s\", \"files\": %s}".formatted(name, template, files)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private ResultActions awaitBuild(String id, String buildId, String status) throws Exception {
		for (int i = 0; i < 50; i++) {
			String body = mvc.perform(get("/api/environments/{id}/builds/{buildId}", id, buildId).with(teacher.token()))
				.andReturn().getResponse().getContentAsString();
			if (status.equals(JsonPath.read(body, "$.build.status"))) {
				break;
			}
			Thread.sleep(100);
		}
		return mvc.perform(get("/api/environments/{id}/builds/{buildId}", id, buildId).with(teacher.token()))
			.andExpect(jsonPath("$.build.status").value(status));
	}

	private boolean outboxCompleted(String buildId) throws InterruptedException {
		for (int i = 0; i < 50; i++) {
			Boolean done = jdbc.sql("select completion_date is not null from event_publication where serialized_event like :id")
				.param("id", "%" + buildId + "%").query(Boolean.class).optional().orElse(false);
			if (done) {
				return true;
			}
			Thread.sleep(100);
		}
		return false;
	}

}
