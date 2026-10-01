package com.proctorlab.contracts;

/** Something the Runner Node reports about a command. */
public sealed interface RunnerEvent permits BuildLog, EnvironmentBuilt, WorkspaceReady, WorkspaceSnapshotted, WorkspaceFrozen,
		WorkspaceFailed, WorkspaceLost, RunStarted, RunFinished, GradeFinished {

	/** The institution the command came from; the API filters on it. */
	String institutionId();

	/** The routing key of this event on the events exchange. */
	String route();

}
