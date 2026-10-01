package com.proctorlab.platform.grading;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.proctorlab.platform.grading.GradingApi.Gradebook;
import com.proctorlab.platform.grading.GradingApi.GradebookRow;

/** Writes the gradebook as CSV (RFC 4180), ready to open in a spreadsheet. */
final class GradebookCsv {

	private GradebookCsv() {
	}

	static String write(Gradebook gradebook) {
		StringBuilder csv = new StringBuilder("email,name,status,submitted_at,auto_submitted,choice_points,coding_points,score,max_score,tests_passed,tests_total,grading\r\n");
		for (GradebookRow row : gradebook.rows()) {
			csv.append(Stream.of(row.email(), row.name(), row.status(), row.submittedAt(), row.autoSubmitted(), row.choicePoints(), row.codingPoints(), row.score(),
					row.maxScore(), row.testsPassed(), row.testsTotal(), row.grading()).map(GradebookCsv::cell).collect(Collectors.joining(","))).append("\r\n");
		}
		return csv.toString();
	}

	private static String cell(Object value) {
		String text = Objects.toString(value, "");
		// A cell that starts like a formula would be run by a spreadsheet: names and emails come from candidates.
		if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 && !text.matches("-?\\d+(\\.\\d+)?")) {
			text = "'" + text;
		}
		boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
		return quote ? '"' + text.replace("\"", "\"\"") + '"' : text;
	}

}
