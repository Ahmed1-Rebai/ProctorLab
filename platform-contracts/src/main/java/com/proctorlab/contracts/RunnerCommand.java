package com.proctorlab.contracts;

/** A command for the Runner Node. */
public sealed interface RunnerCommand permits BuildEnvironment, ProvisionWorkspace, SnapshotWorkspace, FreezeWorkspace, RunCode, GradeCode {

	/** The routing key of this command: it selects the queue the runner takes it from. */
	String route();

}
