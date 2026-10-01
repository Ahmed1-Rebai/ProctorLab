package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.NotFoundException;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.RunKind;

/**
 * Starts a real workspace from environment images and runs code in the pool's sandboxes. Needs a
 * Docker Engine and the images, so it only runs when {@code PROCTORLAB_TEST_IMAGES} is set, e.g.
 * {@code java-maven=plt-test/java-maven:dev,python=plt-test/python:dev}; build an image with
 * {@code docker build environments/<template>}.
 */
@EnabledIfEnvironmentVariable(named = "PROCTORLAB_TEST_IMAGES", matches = ".+")
class EnvironmentImagesDockerTest {

	private static DockerClient docker;

	private static DockerWorkspaces workspaces;

	private static SandboxRunner sandboxes;

	private static RunnerProperties properties;

	@BeforeAll
	static void connect() {
		properties = new RunnerProperties(null, null, null, null, null, null, null, null, null);
		docker = new RunnerConfig().dockerClient(properties);
		workspaces = new DockerWorkspaces(docker, properties);
		sandboxes = new SandboxRunner(docker, workspaces, null, properties);
	}

	@AfterAll
	static void close() throws Exception {
		docker.close();
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "java-maven, exam/Calculator.java, return a + b, return a - b", "python, calculator.py, return a + b, return a - b",
			"node, calculator.js, a + b, a - b", "cpp, calculator.cpp, return a + b, return a - b" })
	void aWorkspaceIsOfflineAndItsCodeRunsInTheSandboxPool(String template, String file, String right, String wrong) throws Exception {
		String image = imageOf(template);
		UUID id = UUID.randomUUID();
		String container = DockerWorkspaces.containerName(id);
		try {
			workspaces.start(id, image);
			assertThat(docker.inspectNetworkCmd().withNetworkId(DockerWorkspaces.networkName(id)).exec().getInternal())
				.as("the workspace's network has no way out").isTrue();
			assertThat(workspaces.exec(container, "curl", "-fsS", "--max-time", "5", "https://example.com"))
				.as("curl google.com / example.com fails in the workspace").isNotZero();
			assertThat(workspaces.exec(container, "curl", "-fsS", "--max-time", "5", "http://1.1.1.1")).isNotZero();

			Path files = workspaces.tarToFile(container, 64L << 20);
			var run = sandboxes.execute(image, "run-" + id, files, RunKind.RUN, 120);
			assertThat(run.outcome()).as(run.output()).isEqualTo(Outcome.SUCCEEDED);
			assertThat(run.output()).contains("2 + 3 = 5");
			var test = sandboxes.execute(image, "test-" + id, files, RunKind.TEST, 120);
			assertThat(test.outcome()).as(test.output()).isEqualTo(Outcome.SUCCEEDED);

			// A candidate's edit is what the sandbox runs: break add() in the workspace.
			String path = DockerWorkspaces.FOLDER + "/" + (template.equals("java-maven") ? "src/main/java/" : "") + file;
			assertThat(workspaces.exec(container, "sed", "-i", "s/" + right + "/" + wrong + "/", path)).isZero();
			Path edited = workspaces.tarToFile(container, 64L << 20);
			var broken = sandboxes.execute(image, "broken-" + id, edited, RunKind.TEST, 120);
			assertThat(broken.outcome()).as(broken.output()).isEqualTo(Outcome.FAILED);
			assertThat(sandboxes.execute(image, "edited-" + id, edited, RunKind.RUN, 120).output()).contains("2 + 3 = -1");

			// Frozen: paused, still archived, then removed.
			workspaces.pause(id);
			assertThat(workspaces.isRunning(id)).isFalse();
			Path archive = workspaces.archive(id, 64L << 20);
			assertThat(Files.size(archive)).isPositive();
			Files.deleteIfExists(archive);
			Files.deleteIfExists(files);
			Files.deleteIfExists(edited);
		}
		finally {
			workspaces.remove(id);
		}
		try {
			docker.inspectContainerCmd(container).exec();
			throw new AssertionError("the container was not removed");
		}
		catch (NotFoundException expected) {
			// removed
		}
	}

	private static String imageOf(String template) {
		for (String entry : System.getenv("PROCTORLAB_TEST_IMAGES").split(",")) {
			if (entry.startsWith(template + "=")) {
				return entry.substring(template.length() + 1);
			}
		}
		org.junit.jupiter.api.Assumptions.abort("No image for " + template + " in PROCTORLAB_TEST_IMAGES");
		return null;
	}

}
