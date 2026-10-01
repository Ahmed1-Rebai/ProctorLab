package com.proctorlab.contracts;

import java.util.UUID;

/** Something the Runner Node reports about a command. */
public sealed interface RunnerEvent permits BuildLog, EnvironmentBuilt {

	UUID buildId();

	String institutionId();

}
