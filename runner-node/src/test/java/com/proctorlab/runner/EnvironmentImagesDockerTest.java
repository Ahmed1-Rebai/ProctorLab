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
		sandboxes = new SandboxRunner(docker, workspaces, null, properties, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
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

	/** The example exam of each template: its hidden tests and reference solution (ten tests, five for C++). */
	@ParameterizedTest(name = "grading {0}")
	@CsvSource({ "java-maven, 10, Calculator.java", "python, 10, calculator.py", "node, 10, calculator.js", "cpp, 5, calculator.cpp" })
	void hiddenTestsGradeAReferenceSolutionAndABrokenOne(String template, int total, String solutionFile) throws Exception {
		String image = imageOf(template);
		java.util.Map<String, String> hidden = files(template, "hidden");
		java.util.Map<String, String> solution = files(template, "solution");
		var grader = new GradeRunner(sandboxes, null, null, properties, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());

		// The reference solution passes every hidden test, starting from the starter project.
		var reference = grader.run(new com.proctorlab.contracts.GradeCode(UUID.randomUUID(), "school", image, null, true, solution, hidden, 240));
		assertThat(reference.outcome()).as(reference.log()).isEqualTo(Outcome.SUCCEEDED);
		assertThat(reference.tests()).as(reference.log()).hasSize(total);
		assertThat(reference.tests()).allSatisfy(test -> assertThat(test.status()).as(test.name() + ": " + test.message()).isEqualTo(com.proctorlab.contracts.TestResult.Status.PASSED));

		// The same, with two functions that do not work: those tests fail, the others pass.
		java.util.Map<String, String> broken = new java.util.HashMap<>(solution);
		String path = solution.keySet().iterator().next();
		String code = solution.get(path);
		broken.put(path, switch (template) {
			case "java-maven" -> code.replace("return a >= b ? a : b;", "return a;").replace("return result;", "return 0;");
			case "python" -> code.replace("return a if a >= b else b", "return a").replace("    return result", "    return 0");
			case "node" -> code.replace("(a >= b ? a : b)", "a").replace("return result", "return 0");
			default -> code.replace("a >= b ? a : b", "a").replace("a * b", "0");
		});
		var partial = grader.run(new com.proctorlab.contracts.GradeCode(UUID.randomUUID(), "school", image, null, true, broken, hidden, 240));
		long passed = partial.tests().stream().filter(test -> test.status() == com.proctorlab.contracts.TestResult.Status.PASSED).count();
		assertThat(partial.tests()).as(partial.log()).hasSize(total);
		assertThat(passed).as(partial.tests().toString()).isEqualTo(total - 2);

		// Without a solution the starter has no such functions: nothing builds (Java, C++) or the tests fail.
		var starter = grader.run(new com.proctorlab.contracts.GradeCode(UUID.randomUUID(), "school", image, null, true, java.util.Map.of(), hidden, 240));
		assertThat(starter.outcome()).isEqualTo(Outcome.SUCCEEDED);
		assertThat(starter.tests().stream().filter(test -> test.status() == com.proctorlab.contracts.TestResult.Status.PASSED).count()).isLessThan(total);
	}

	private static java.util.Map<String, String> files(String template, String kind) throws java.io.IOException {
		Path root = Path.of("..", "environments", template, "example", kind);
		try (var paths = Files.walk(root)) {
			java.util.Map<String, String> files = new java.util.TreeMap<>();
			for (Path file : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
				files.put(root.relativize(file).toString(), Files.readString(file));
			}
			return files;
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
