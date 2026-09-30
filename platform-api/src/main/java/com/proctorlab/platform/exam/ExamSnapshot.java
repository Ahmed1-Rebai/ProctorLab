package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The exam as it was when a session was scheduled, stored with the session. Candidates answer
 * and are graded against this copy, so later edits to the exam never change a running session.
 */
public record ExamSnapshot(String title, String description, int durationMinutes, SecurityLevel securityLevel,
		List<Item> items) {

	public record Item(UUID id, int position, BigDecimal points, ItemContent content) {
	}

	static ExamSnapshot of(Exam exam) {
		return new ExamSnapshot(exam.getTitle(), exam.getDescription(), exam.getDurationMinutes(),
				exam.getSecurityLevel(), exam.getItems().stream()
					.map(item -> new Item(item.getId(), item.getPosition(), item.getPoints(), item.getContent()))
					.toList());
	}

	public BigDecimal maxScore() {
		return items.stream().map(Item::points).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	public Optional<Item> item(UUID id) {
		return items.stream().filter(item -> item.id().equals(id)).findFirst();
	}

}
