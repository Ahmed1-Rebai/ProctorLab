package com.proctorlab.runner;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.proctorlab.contracts.TestResult;
import com.proctorlab.contracts.TestResult.Status;

/**
 * Reads what a grading script printed: the JUnit XML reports of the test tool (Surefire, pytest,
 * Node's test runner, CTest all write this format), each between two marker lines, and the output
 * around them. The reports come from the candidate's sandbox, so they are parsed as untrusted XML.
 */
final class JunitReports {

	/**
	 * Printed once by the grading script after the candidate's code has stopped: only what follows its
	 * last occurrence is read as reports, so output of the candidate's code cannot pass for them.
	 */
	static final String FINAL = "##PROCTORLAB-FINAL##";

	static final String BEGIN = "##PROCTORLAB-REPORT-BEGIN##";

	static final String END = "##PROCTORLAB-REPORT-END##";

	private static final int MESSAGE_LIMIT = 2000;

	/** What a grading script printed, split into the log around the reports and the reports. */
	record Printed(String log, List<String> reports) {
	}

	private JunitReports() {
	}

	static Printed split(String output) {
		int last = output.lastIndexOf(FINAL);
		if (last < 0) {
			return new Printed(output, List.of());
		}
		String printedByScript = output.substring(last + FINAL.length());
		List<String> reports = new ArrayList<>();
		StringBuilder log = new StringBuilder(output.substring(0, last));
		output = printedByScript;
		int position = 0;
		while (true) {
			int begin = output.indexOf(BEGIN, position);
			if (begin < 0) {
				break;
			}
			int end = output.indexOf(END, begin);
			if (end < 0) {
				break; // cut off: the rest is not a complete report
			}
			reports.add(output.substring(begin + BEGIN.length(), end).strip());
			position = end + END.length();
		}
		return new Printed(log.toString(), reports);
	}

	/** The tests of the reports; a report that cannot be read is skipped. */
	static List<TestResult> parse(List<String> reports) {
		List<TestResult> tests = new ArrayList<>();
		for (String report : reports) {
			try {
				tests.addAll(parse(report));
			}
			catch (Exception e) {
				// not XML: the log has what the tool printed
			}
		}
		return tests;
	}

	static List<TestResult> parse(String xml) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setXIncludeAware(false);
		factory.setExpandEntityReferences(false);
		DocumentBuilder builder = factory.newDocumentBuilder();
		var document = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		NodeList cases = document.getElementsByTagName("testcase");
		List<TestResult> tests = new ArrayList<>();
		for (int i = 0; i < cases.getLength(); i++) {
			Element testcase = (Element) cases.item(i);
			Status status = Status.PASSED;
			String message = null;
			for (Node child = testcase.getFirstChild(); child != null; child = child.getNextSibling()) {
				if (!(child instanceof Element element)) {
					continue;
				}
				Status found = switch (element.getTagName()) {
					case "failure" -> Status.FAILED;
					case "error" -> Status.ERROR;
					case "skipped" -> Status.SKIPPED;
					default -> null;
				};
				if (found != null) {
					status = found;
					String text = element.getAttribute("message");
					message = cut(text.isBlank() ? element.getTextContent().strip() : text);
					break;
				}
			}
			String suite = testcase.getAttribute("classname");
			tests.add(new TestResult(testcase.getAttribute("name"), suite.isBlank() ? null : suite, status, message, seconds(testcase.getAttribute("time"))));
		}
		return tests;
	}

	private static double seconds(String time) {
		try {
			return time.isBlank() ? 0 : Double.parseDouble(time);
		}
		catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String cut(String text) {
		return text.length() > MESSAGE_LIMIT ? text.substring(0, MESSAGE_LIMIT) + "…" : text;
	}

}
