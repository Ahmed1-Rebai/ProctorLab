package com.proctorlab.contracts;

/** What a run does with the candidate's files; each is a script in the environment image. */
public enum RunKind {

	/** Build and run the program. */
	RUN("/opt/proctorlab/run.sh"),

	/** Run the project's tests. */
	TEST("/opt/proctorlab/test.sh");

	private final String script;

	RunKind(String script) {
		this.script = script;
	}

	public String script() {
		return script;
	}

}
