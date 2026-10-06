package com.proctorlab.platform.proctoring;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/**
 * How worrying an attempt looks now: each flag adds its weight, which halves every 10 minutes, so a
 * single old flag fades while a burst of recent ones stands out. Dismissed flags do not count. The
 * score (0–100) gives a level: green below 20, orange below 50, red from 50.
 */
public final class RiskEngine {

	public enum RiskLevel {
		LOW, MEDIUM, HIGH
	}

	public record Risk(int score, RiskLevel level) {
	}

	/** One flag as the engine sees it: when the server received it, and whether a proctor dismissed it. */
	public record Flag(ProctoringEventType type, Instant receivedAt, boolean dismissed) {
	}

	static final Duration HALF_LIFE = Duration.ofMinutes(10);

	/** A phone, another person, a second screen or a blocked program alone is enough for red. */
	static final Map<ProctoringEventType, Integer> WEIGHTS = new EnumMap<>(Map.ofEntries(
			Map.entry(ProctoringEventType.PHONE_DETECTED, 60),
			Map.entry(ProctoringEventType.MULTIPLE_FACES, 60),
			Map.entry(ProctoringEventType.HEADPHONES_DETECTED, 30),
			Map.entry(ProctoringEventType.DEVICE_DETECTED, 30),
			Map.entry(ProctoringEventType.DISPLAY_ADDED, 50),
			Map.entry(ProctoringEventType.PROHIBITED_PROCESS, 50),
			Map.entry(ProctoringEventType.HEARTBEAT_MISSED, 40),
			Map.entry(ProctoringEventType.CAMERA_UNAVAILABLE, 40),
			Map.entry(ProctoringEventType.FACE_MISSING, 25),
			Map.entry(ProctoringEventType.GAZE_AWAY, 20),
			Map.entry(ProctoringEventType.FOCUS_LOST, 15),
			Map.entry(ProctoringEventType.CLIENT_RESTARTED, 15),
			Map.entry(ProctoringEventType.SEQUENCE_GAP, 10),
			Map.entry(ProctoringEventType.SHORTCUT_BLOCKED, 5),
			Map.entry(ProctoringEventType.EXIT_ATTEMPT, 5)));

	static final int MEDIUM = 20;

	static final int HIGH = 50;

	private RiskEngine() {
	}

	public static Risk of(Collection<Flag> flags, Instant now) {
		double score = 0;
		for (Flag flag : flags) {
			int weight = WEIGHTS.getOrDefault(flag.type(), 0);
			if (weight == 0 || flag.dismissed()) {
				continue;
			}
			double halfLives = Math.max(0, Duration.between(flag.receivedAt(), now).toMillis()) / (double) HALF_LIFE.toMillis();
			score += weight * Math.pow(0.5, halfLives);
		}
		int rounded = (int) Math.min(100, Math.round(score));
		RiskLevel level = rounded >= HIGH ? RiskLevel.HIGH : rounded >= MEDIUM ? RiskLevel.MEDIUM : RiskLevel.LOW;
		return new Risk(rounded, level);
	}

}
