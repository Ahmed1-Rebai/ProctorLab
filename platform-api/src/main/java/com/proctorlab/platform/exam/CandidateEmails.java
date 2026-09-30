package com.proctorlab.platform.exam;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads candidate emails typed by a teacher or exported from a spreadsheet: one per line, or
 * separated by commas, semicolons or spaces. A header cell named "email" is ignored.
 */
record CandidateEmails(Set<String> valid, List<String> invalid) {

	private static final Pattern SEPARATORS = Pattern.compile("[\\s,;]+");

	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	private static final Pattern CSV_CELLS = Pattern.compile("[,;\t]");

	/**
	 * From a CSV export: when the first line has a column named "email", only that column is read
	 * (names and other columns are ignored); otherwise every cell is read.
	 */
	static CandidateEmails parseCsv(List<String> lines) {
		if (lines.isEmpty()) {
			return parse(lines);
		}
		String[] header = CSV_CELLS.split(lines.getFirst(), -1);
		for (int column = 0; column < header.length; column++) {
			String name = header[column].replace("\"", "").strip().toLowerCase(Locale.ROOT);
			if (name.equals("email") || name.equals("e-mail")) {
				int emailColumn = column;
				return parse(lines.stream().skip(1).map(line -> {
					String[] cells = CSV_CELLS.split(line, -1);
					return emailColumn < cells.length ? cells[emailColumn] : "";
				}).toList());
			}
		}
		return parse(lines);
	}

	static CandidateEmails parse(Iterable<String> entries) {
		Set<String> valid = new LinkedHashSet<>();
		List<String> invalid = new ArrayList<>();
		for (String entry : entries) {
			for (String token : SEPARATORS.split(entry == null ? "" : entry.strip())) {
				String cell = token.replace("\"", "").strip().toLowerCase(Locale.ROOT);
				if (cell.isEmpty() || cell.equals("email") || cell.equals("e-mail")) {
					continue;
				}
				if (EMAIL.matcher(cell).matches()) {
					valid.add(cell);
				}
				else {
					invalid.add(token.strip());
				}
			}
		}
		return new CandidateEmails(valid, invalid);
	}

}
