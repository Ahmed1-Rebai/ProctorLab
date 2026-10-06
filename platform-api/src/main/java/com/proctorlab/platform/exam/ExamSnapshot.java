package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * The exam as it was when a session was scheduled, stored with the session. Candidates answer
 * and are graded against this copy, so later edits to the exam never change a running session.
 */
public record ExamSnapshot(String title, String description, int durationMinutes, SecurityLevel securityLevel,
		List<Item> items, @Nullable CheckInPolicy checkIn) {

	public record Item(UUID id, int position, BigDecimal points, ItemContent content) {
	}

	static ExamSnapshot of(Exam exam) {
		return new ExamSnapshot(exam.getTitle(), exam.getDescription(), exam.getDurationMinutes(),
				exam.getSecurityLevel(), exam.getItems().stream()
					.map(item -> new Item(item.getId(), item.getPosition(), item.getPoints(), item.getContent()))
					.toList(), exam.getCheckIn());
	}

	/** This snapshot with each coding task tied to the image to start (see {@link Coding}). */
	ExamSnapshot pinned(java.util.function.Function<Coding, String> imageOf) {
		return new ExamSnapshot(title, description, durationMinutes, securityLevel, items.stream()
			.map(item -> item.content() instanceof Coding coding
					? new Item(item.id(), item.position(), item.points(), coding.withImage(imageOf.apply(coding)))
					: item)
			.toList(), checkIn);
	}

	/** How the check-in of this session ends; sessions scheduled before the setting existed keep the old way. */
	public CheckInPolicy checkInPolicy() {
		return checkIn == null ? CheckInPolicy.LEGACY : checkIn;
	}

	public BigDecimal maxScore() {
		return items.stream().map(Item::points).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	public Optional<Item> item(UUID id) {
		return items.stream().filter(item -> item.id().equals(id)).findFirst();
	}

}
