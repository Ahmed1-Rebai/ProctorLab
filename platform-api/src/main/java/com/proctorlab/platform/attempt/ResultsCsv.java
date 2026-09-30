package com.proctorlab.platform.attempt;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.proctorlab.platform.attempt.AttemptApi.ResultRow;

/** Writes results as CSV (RFC 4180), ready to open in a spreadsheet. */
final class ResultsCsv {

	private ResultsCsv() {
	}

	static String write(List<ResultRow> rows) {
		StringBuilder csv = new StringBuilder("email,name,status,started_at,submitted_at,auto_submitted,score,max_score\r\n");
		for (ResultRow row : rows) {
			csv.append(Stream.of(row.email(), row.name(), row.status(), row.startedAt(), row.submittedAt(),
					row.autoSubmitted(), row.score(), row.maxScore())
				.map(ResultsCsv::cell)
				.collect(Collectors.joining(","))).append("\r\n");
		}
		return csv.toString();
	}

	private static String cell(Object value) {
		String text = Objects.toString(value, "");
		boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
		return quote ? '"' + text.replace("\"", "\"\"") + '"' : text;
	}

}
