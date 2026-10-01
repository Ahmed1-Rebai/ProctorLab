package com.proctorlab.contracts;

/**
 * RabbitMQ names shared by the Platform API and the Runner Node. Commands go to the runner through
 * a direct exchange; a command the runner cannot handle ends up in the dead-letter queue. The
 * runner's results go back through a second exchange.
 */
public final class Messaging {

	private Messaging() {
	}

	/** Commands for the runner (BuildEnvironment, …), routed by their key. */
	public static final String COMMANDS = "proctorlab.runner.commands";

	public static final String COMMANDS_QUEUE = "runner.commands";

	/** Commands rejected after their retries. */
	public static final String DEAD_LETTERS = "proctorlab.runner.dead-letters";

	public static final String DEAD_LETTERS_QUEUE = "runner.commands.dead";

	/** What the runner reports (BuildLog, EnvironmentBuilt). */
	public static final String EVENTS = "proctorlab.runner.events";

	public static final String API_EVENTS_QUEUE = "api.runner-events";

	public static final String BUILD = "build";

	/** Only these classes are read from messages. */
	public static final String TRUSTED_PACKAGE = "com.proctorlab.contracts";

}
