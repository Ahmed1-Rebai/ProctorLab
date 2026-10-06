package com.proctorlab.platform.attempt;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * For the grading module: records the points a coding task earned. The grading runs in the
 * background, with no signed-in user, so this works on the attempts table directly and names the
 * institution. The points are part of the score; submitting afterwards keeps them (see
 * {@link Attempt#submit}).
 */
@Component
public class AttemptScores {

	private final JdbcClient jdbc;

	private final org.springframework.context.ApplicationEventPublisher events;

	AttemptScores(JdbcClient jdbc, org.springframework.context.ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.events = events;
	}

	/** Sets the coding task's points; the score changes by the difference with the points awarded before. */
	@Transactional
	public void awardCoding(UUID attemptId, String institutionId, BigDecimal points) {
		jdbc.sql("""
				update attempts
				set score = coalesce(score, 0) - coalesce(coding_points, 0) + :points, coding_points = :points, version = version + 1
				where id = :id and institution_id = :institution
				""")
			.param("points", points).param("id", attemptId).param("institution", institutionId).update();
		events.publishEvent(new AttemptScored(attemptId, institutionId));
	}

}
