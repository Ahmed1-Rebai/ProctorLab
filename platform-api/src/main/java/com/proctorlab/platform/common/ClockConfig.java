package com.proctorlab.platform.common;

import java.time.Clock;
import java.time.ZoneOffset;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One clock for the whole application, so tests can control time. It ticks in milliseconds, the
 * precision kept in JSON and safely stored by PostgreSQL.
 */
@Configuration
class ClockConfig {

	@Bean
	Clock clock() {
		return Clock.tickMillis(ZoneOffset.UTC);
	}

}
