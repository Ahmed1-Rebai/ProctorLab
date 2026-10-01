package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.proctorlab.contracts.Template;

class BuildContextTest {

	@Test
	void copiesTheTemplateFromTheJar() throws Exception {
		Path directory;
		try (BuildContext context = BuildContext.prepare(Template.JAVA_MAVEN, Map.of())) {
			directory = context.directory();
			assertThat(directory.resolve("Dockerfile")).content().contains("FROM codercom/code-server");
			assertThat(directory.resolve("check.sh")).exists();
			assertThat(directory.resolve("workspace/pom.xml")).content().contains("junit-bom");
			assertThat(directory.resolve("workspace/src/test/java/exam/CalculatorTest.java")).exists();
		}
		assertThat(Files.exists(directory)).as("removed when closed").isFalse();
	}

	@Test
	void theTeachersFilesReplaceTheStarterOnes() throws Exception {
		try (BuildContext context = BuildContext.prepare(Template.PYTHON, Map.of("requirements.txt", "pytest==8.4.2\nrequests==2.32.5\n"))) {
			assertThat(context.directory().resolve("workspace/requirements.txt")).content().contains("requests==2.32.5");
			assertThat(context.directory().resolve("workspace/calculator.py")).exists();
		}
	}

	@Test
	void refusesOtherFiles() {
		for (String name : new String[] { "Dockerfile", "../check.sh", "src/Main.java", "requirements.txt" }) {
			assertThatThrownBy(() -> BuildContext.prepare(Template.JAVA_MAVEN, Map.of(name, "x")))
				.as(name).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("pom.xml");
		}
	}

	@Test
	void everyTemplateHasADockerfileAndACheck() throws Exception {
		for (Template template : Template.values()) {
			try (BuildContext context = BuildContext.prepare(template, Map.of())) {
				assertThat(context.directory().resolve("Dockerfile")).as(template.name()).content().contains(EnvironmentBuilder.CHECK_SCRIPT);
				assertThat(context.directory().resolve("check.sh")).as(template.name()).exists();
			}
		}
	}

}
