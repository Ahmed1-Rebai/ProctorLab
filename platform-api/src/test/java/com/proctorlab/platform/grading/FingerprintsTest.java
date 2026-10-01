package com.proctorlab.platform.grading;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.proctorlab.platform.grading.GradingApi.Gradebook;
import com.proctorlab.platform.grading.GradingApi.GradebookRow;
import com.proctorlab.platform.attempt.AttemptApi.CandidateStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

class FingerprintsTest {

	@Test
	void identifiesTheImageTheHiddenTestsAndTheSolution() {
		Map<String, String> tests = Map.of("a/T.java", "test", "b/U.java", "other");
		Map<String, String> solution = Map.of("src/C.java", "code");
		String fingerprint = Fingerprints.of("image:1", tests, solution);
		assertThat(fingerprint).hasSize(64).isEqualTo(Fingerprints.of("image:1", new LinkedHashMap<>(Map.of("b/U.java", "other", "a/T.java", "test")), solution));
		assertThat(Fingerprints.of("image:2", tests, solution)).isNotEqualTo(fingerprint);
		assertThat(Fingerprints.of("image:1", Map.of("a/T.java", "test!", "b/U.java", "other"), solution)).isNotEqualTo(fingerprint);
		assertThat(Fingerprints.of("image:1", tests, Map.of())).isNotEqualTo(fingerprint);
		// Moving a file from the tests to the solution, or splitting a name differently, changes it.
		assertThat(Fingerprints.of("i", Map.of("a", "bc"), Map.of())).isNotEqualTo(Fingerprints.of("i", Map.of("ab", "c"), Map.of()));
		assertThat(Fingerprints.of("i", Map.of("a", "b"), Map.of())).isNotEqualTo(Fingerprints.of("i", Map.of(), Map.of("a", "b")));
	}

	@Test
	void theGradebookCsvIsSafeToOpenInASpreadsheet() {
		GradebookRow row = new GradebookRow(null, "ann@school.test", "=HYPERLINK(\"http://evil\")", CandidateStatus.SUBMITTED, Instant.parse("2026-12-14T10:00:00Z"), false,
				new BigDecimal("2.00"), new BigDecimal("8.00"), new BigDecimal("10.00"), new BigDecimal("12.00"), 8, 10, GradingApi.GradingStatus.GRADED);
		String csv = GradebookCsv.write(new Gradebook(true, List.of(row), new BigDecimal("10.00"), 1, 0));
		assertThat(csv.lines().toList()).containsExactly(
				"email,name,status,submitted_at,auto_submitted,choice_points,coding_points,score,max_score,tests_passed,tests_total,grading",
				"ann@school.test,\"'=HYPERLINK(\"\"http://evil\"\")\",SUBMITTED,2026-12-14T10:00:00Z,false,2.00,8.00,10.00,12.00,8,10,GRADED");
	}

}
