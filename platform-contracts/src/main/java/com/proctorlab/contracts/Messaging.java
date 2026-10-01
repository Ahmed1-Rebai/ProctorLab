package com.proctorlab.contracts;

/**
 * RabbitMQ names shared by the Platform API and the Runner Node. Commands go to the runner through
 * a direct exchange; a command the runner cannot handle ends up in the dead-letter queue. The
 * runner's results go back through a second exchange.
 */
public final class Messaging {

	private Messaging() {
	}

	/** Commands for the runner, routed by their key: build, workspace or run. */
	public static final String COMMANDS = "proctorlab.runner.commands";

	/** Builds: long, and one at a time. */
	public static final String COMMANDS_QUEUE = "runner.commands";

	/** Workspace commands (provision, snapshot, freeze): quick, several at once. */
	public static final String WORKSPACES_QUEUE = "runner.workspaces";

	/**
	 * Code runs. The runner has as many consumers on it as the pool has slots, so a run waits here
	 * until a slot is free.
	 */
	public static final String RUNS_QUEUE = "runner.runs";

	/** Commands rejected after their retries. */
	public static final String DEAD_LETTERS = "proctorlab.runner.dead-letters";

	public static final String DEAD_LETTERS_QUEUE = "runner.commands.dead";

	/** What the runner reports. */
	public static final String EVENTS = "proctorlab.runner.events";

	/** The API's queue for what the runner reports about builds. */
	public static final String API_EVENTS_QUEUE = "api.runner-events";

	/** The API's queue for what the runner reports about workspaces and runs. */
	public static final String API_WORKSPACE_EVENTS_QUEUE = "api.workspace-events";

	/** The API's queue for what the runner reports about grading. */
	public static final String API_GRADING_EVENTS_QUEUE = "api.grading-events";

	public static final String BUILD = "build";

	public static final String WORKSPACE = "workspace";

	public static final String RUN = "run";

	/** What the runner reports about grading (GradeFinished). */
	public static final String GRADE = "grade";

	/** Only these classes are read from messages. */
	public static final String TRUSTED_PACKAGE = "com.proctorlab.contracts";

}
