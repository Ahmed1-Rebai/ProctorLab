package com.proctorlab.platform.proctoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.proctorlab.platform.proctoring.RiskEngine.Flag;
import com.proctorlab.platform.proctoring.RiskEngine.Risk;
import com.proctorlab.platform.proctoring.RiskEngine.RiskLevel;

class RiskEngineTest {

	private static final Instant NOW = Instant.parse("2026-11-23T10:00:00Z");

	private static Flag flag(ProctoringEventType type, int minutesAgo) {
		return new Flag(type, NOW.minus(Duration.ofMinutes(minutesAgo)), false);
	}

	@Test
	void anAttemptWithoutFlagsIsGreen() {
		assertThat(RiskEngine.of(List.of(), NOW)).isEqualTo(new Risk(0, RiskLevel.LOW));
		assertThat(RiskEngine.of(List.of(flag(ProctoringEventType.FOCUS_RETURNED, 0)), NOW)).isEqualTo(new Risk(0, RiskLevel.LOW));
	}

	@Test
	void aPhoneTurnsTheSeatRedAtOnce() {
		assertThat(RiskEngine.of(List.of(flag(ProctoringEventType.PHONE_DETECTED, 0)), NOW)).isEqualTo(new Risk(60, RiskLevel.HIGH));
	}

	@Test
	void flagsFadeWithTime() {
		// 60 → 30 after 10 minutes (orange), → 15 after 20 minutes (green again).
		assertThat(RiskEngine.of(List.of(flag(ProctoringEventType.PHONE_DETECTED, 10)), NOW)).isEqualTo(new Risk(30, RiskLevel.MEDIUM));
		assertThat(RiskEngine.of(List.of(flag(ProctoringEventType.PHONE_DETECTED, 20)), NOW)).isEqualTo(new Risk(15, RiskLevel.LOW));
	}

	@Test
	void smallFlagsAddUp() {
		List<Flag> glances = List.of(flag(ProctoringEventType.GAZE_AWAY, 0), flag(ProctoringEventType.GAZE_AWAY, 1),
				flag(ProctoringEventType.FOCUS_LOST, 2));
		Risk risk = RiskEngine.of(glances, NOW);
		assertThat(risk.level()).isEqualTo(RiskLevel.HIGH);
		assertThat(risk.score()).isBetween(50, 55);
	}

	@Test
	void theScoreStopsAtOneHundred() {
		List<Flag> many = List.of(flag(ProctoringEventType.PHONE_DETECTED, 0), flag(ProctoringEventType.MULTIPLE_FACES, 0),
				flag(ProctoringEventType.DISPLAY_ADDED, 0));
		assertThat(RiskEngine.of(many, NOW).score()).isEqualTo(100);
	}

	@Test
	void dismissedFlagsDoNotCount() {
		Flag dismissed = new Flag(ProctoringEventType.PHONE_DETECTED, NOW, true);
		assertThat(RiskEngine.of(List.of(dismissed, flag(ProctoringEventType.GAZE_AWAY, 0)), NOW)).isEqualTo(new Risk(20, RiskLevel.MEDIUM));
	}

}
