package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.proctorlab.contracts.TestResult;
import com.proctorlab.contracts.TestResult.Status;

class JunitReportsTest {

	private static final String SUREFIRE = """
			<?xml version="1.0" encoding="UTF-8"?>
			<testsuite name="exam.HiddenCalculatorTest" tests="4" errors="1" skipped="1" failures="1" time="0.05">
			  <properties><property name="java.version" value="25"/></properties>
			  <testcase name="adds" classname="exam.HiddenCalculatorTest" time="0.001"/>
			  <testcase name="subtracts" classname="exam.HiddenCalculatorTest" time="0.002">
			    <failure message="expected: &lt;1&gt; but was: &lt;5&gt;" type="org.opentest4j.AssertionFailedError">org.opentest4j.AssertionFailedError: expected</failure>
			  </testcase>
			  <testcase name="divides" classname="exam.HiddenCalculatorTest" time="0.003">
			    <error type="java.lang.ArithmeticException">java.lang.ArithmeticException: / by zero
			      at exam.Calculator.divide</error>
			  </testcase>
			  <testcase name="later" classname="exam.HiddenCalculatorTest" time="0"><skipped/></testcase>
			</testsuite>
			""";

	private static final String PYTEST = """
			<?xml version="1.0" encoding="utf-8"?><testsuites name="pytest tests"><testsuite name="pytest" errors="0" failures="1" skipped="0" tests="2" time="0.02">
			<testcase classname="test_hidden" name="test_add" time="0.000"/>
			<testcase classname="test_hidden" name="test_sub" time="0.001"><failure message="assert 5 == 1">def test_sub():
			&gt;       assert sub(3, 2) == 1
			E       assert 5 == 1</failure></testcase></testsuite></testsuites>
			""";

	private static final String NODE = """
			<?xml version="1.0" encoding="utf-8"?>
			<testsuites>
			<testsuite name="hidden.test.js" time="0.4" disabled="0" errors="0" tests="2" failures="1" skipped="0" hostname="x">
			  <testcase name="adds" time="0.001" classname="test"/>
			  <testcase name="subtracts" time="0.002" classname="test"><failure type="testCodeFailure" message="Expected values to be strictly equal:&#10;&#10;5 !== 1&#10;">AssertionError</failure></testcase>
			</testsuite></testsuites>
			""";

	private static final String CTEST = """
			<?xml version="1.0" encoding="UTF-8"?>
			<testsuite name="(empty)" tests="2" failures="1" disabled="0" skipped="0" hostname="" time="0.02" errors="0" timestamp="">
			  <testcase name="hidden_calculator" classname="hidden_calculator" time="0.01" status="run"/>
			  <testcase name="hidden_subtract" classname="hidden_subtract" time="0.01" status="fail"><failure message="Failed"/></testcase>
			</testsuite>
			""";

	@Test
	void readsSurefireReports() throws Exception {
		List<TestResult> tests = JunitReports.parse(SUREFIRE);
		assertThat(tests).extracting(TestResult::name).containsExactly("adds", "subtracts", "divides", "later");
		assertThat(tests).extracting(TestResult::status).containsExactly(Status.PASSED, Status.FAILED, Status.ERROR, Status.SKIPPED);
		assertThat(tests.get(0).suite()).isEqualTo("exam.HiddenCalculatorTest");
		assertThat(tests.get(1).message()).isEqualTo("expected: <1> but was: <5>");
		assertThat(tests.get(2).message()).startsWith("java.lang.ArithmeticException: / by zero");
		assertThat(tests.get(1).seconds()).isEqualTo(0.002);
		assertThat(tests.get(0).message()).isNull();
	}

	@Test
	void readsPytestNodeAndCtestReportsToo() throws Exception {
		assertThat(JunitReports.parse(PYTEST)).extracting(TestResult::name, TestResult::status)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("test_add", Status.PASSED), org.assertj.core.groups.Tuple.tuple("test_sub", Status.FAILED));
		assertThat(JunitReports.parse(NODE).get(1).message()).startsWith("Expected values to be strictly equal");
		assertThat(JunitReports.parse(CTEST)).extracting(TestResult::status).containsExactly(Status.PASSED, Status.FAILED);
	}

	@Test
	void splitsWhatTheScriptPrintedIntoTheLogAndTheReports() {
		String output = "[INFO] Building\n[INFO] BUILD SUCCESS\n" + JunitReports.FINAL + "\n" + JunitReports.BEGIN + "\n" + SUREFIRE + "\n"
				+ JunitReports.END + "\n" + JunitReports.BEGIN + "\n" + PYTEST + "\n" + JunitReports.END + "\n";
		JunitReports.Printed printed = JunitReports.split(output);
		assertThat(printed.reports()).hasSize(2);
		assertThat(printed.log()).contains("[INFO] Building", "BUILD SUCCESS").doesNotContain("<testsuite");
		assertThat(JunitReports.parse(printed.reports())).hasSize(6);
		// A report that was cut off is not a report.
		assertThat(JunitReports.split("log\n" + JunitReports.FINAL + "\n" + JunitReports.BEGIN + "\n<testsuite>").reports()).isEmpty();
		assertThat(JunitReports.split("just a log").log()).isEqualTo("just a log");
		assertThat(JunitReports.split("just a log").reports()).isEmpty();
	}

	@Test
	void whatTheCandidatesCodePrintedCannotPassForAReport() {
		// The candidate's tests print a perfect report, but nothing real follows: the script prints the final marker once the code stopped.
		String forged = "[INFO] running\n" + JunitReports.BEGIN + "\n<testsuite><testcase name=\"everything\"/></testsuite>\n" + JunitReports.END + "\n";
		assertThat(JunitReports.split(forged).reports()).isEmpty();
		assertThat(JunitReports.split(forged + JunitReports.FINAL + "\n").reports()).isEmpty();
		// The candidate prints the final marker too, but the script's comes last.
		JunitReports.Printed printed = JunitReports.split(forged + JunitReports.FINAL + "\n" + JunitReports.FINAL + "\n" + JunitReports.BEGIN + "\n"
				+ CTEST + "\n" + JunitReports.END + "\n");
		assertThat(JunitReports.parse(printed.reports())).extracting(TestResult::name).containsExactly("hidden_calculator", "hidden_subtract");
	}

	@Test
	void whatIsNotAReportIsLeftOut() {
		String external = """
				<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><testsuite><testcase name="&e;"/></testsuite>
				""";
		assertThat(JunitReports.parse(List.of("not xml at all", external, "<testsuite><testcase name=\"ok\"/></testsuite>")))
			.extracting(TestResult::name).containsExactly("ok");
	}

	@Test
	void theSandboxTarHasTheCandidatesFilesThenTheTeachersWhichWin(@TempDir Path dir) throws Exception {
		ByteArrayOutputStream tar = new ByteArrayOutputStream();
		try (TarArchiveOutputStream out = new TarArchiveOutputStream(new GZIPOutputStream(tar))) {
			add(out, "workspace/", null);
			add(out, "workspace/src/App.java", "candidate's code");
			add(out, "workspace/src/HiddenTest.java", "candidate's fake test");
			add(out, "other/ignored.txt", "not in the workspace folder");
		}
		Path archive = dir.resolve("a.tar.gz");
		Files.write(archive, tar.toByteArray());

		Path input = GradeInputs.build(archive, Map.of("src/App.java", "the solution"), Map.of("src/HiddenTest.java", "the real test"), 1 << 20);
		List<String> entries = new java.util.ArrayList<>();
		try (TarArchiveInputStream in = new TarArchiveInputStream(new ByteArrayInputStream(Files.readAllBytes(input)))) {
			TarArchiveEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				entries.add(entry.getName() + (entry.isFile() ? "=" + new String(in.readAllBytes(), StandardCharsets.UTF_8) : ""));
			}
		}
		// Files that come later replace the earlier ones when the sandbox unpacks them.
		assertThat(entries).containsExactly("workspace/", "workspace/src/App.java=candidate's code",
				"workspace/src/HiddenTest.java=candidate's fake test", "workspace/src/App.java=the solution", "workspace/src/HiddenTest.java=the real test");

		// Without the candidate's files (a reference check), and with paths that leave the workspace.
		assertThat(Files.size(GradeInputs.build(null, Map.of(), Map.of("t.py", "x"), 1 << 20))).isPositive();
		for (String path : List.of("../x", "/etc/x", "a/../../x", "")) {
			org.assertj.core.api.Assertions.assertThatThrownBy(() -> GradeInputs.build(null, Map.of(), Map.of(path, "x"), 1 << 20))
				.isInstanceOf(IllegalArgumentException.class);
		}
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> GradeInputs.build(archive, Map.of(), Map.of(), 10))
			.hasMessageContaining("bigger");
	}

	private static void add(TarArchiveOutputStream out, String name, String content) throws Exception {
		TarArchiveEntry entry = new TarArchiveEntry(name);
		if (content != null) {
			byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
			entry.setSize(bytes.length);
			out.putArchiveEntry(entry);
			out.write(bytes);
		}
		else {
			out.putArchiveEntry(entry);
		}
		out.closeArchiveEntry();
	}

}
