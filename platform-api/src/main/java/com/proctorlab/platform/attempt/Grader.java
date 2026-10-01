package com.proctorlab.platform.attempt;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.exam.MultipleChoice;

/**
 * Marks answers against the session's copy of the exam. A multiple-choice question earns its points
 * only when the selected options are exactly the correct ones (no partial credit).
 */
final class Grader {

	private Grader() {
	}

	static Map<UUID, BigDecimal> grade(ExamSnapshot exam, Map<UUID, List<String>> answers) {
		Map<UUID, BigDecimal> points = new HashMap<>();
		for (ExamSnapshot.Item item : exam.items()) {
			Set<String> selected = new HashSet<>(answers.getOrDefault(item.id(), List.of()));
			boolean right = switch (item.content()) {
				case MultipleChoice question -> !selected.isEmpty() && selected.equals(correctOptions(question));
				// Graded by the teacher's hidden tests once the exam is over (automatic grading, a later phase).
				case Coding coding -> false;
			};
			points.put(item.id(), right ? item.points() : BigDecimal.ZERO);
		}
		return points;
	}

	private static Set<String> correctOptions(MultipleChoice question) {
		Set<String> correct = new HashSet<>();
		question.options().stream().filter(MultipleChoice.Option::correct).forEach(option -> correct.add(option.id()));
		return correct;
	}

}
