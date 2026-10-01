package com.proctorlab.contracts;

import java.util.Map;
import java.util.UUID;

/**
 * Grade a candidate's work with the teacher's hidden tests, in a sandbox of the shared pool (the
 * same slots as the candidates' runs, so grading never needs machines of its own). The sandbox is
 * made from {@code image} and receives the files of {@code archiveKey} (the workspace archive in the
 * object storage; none for a reference check, which starts from the starter project), then the
 * {@code solution} files, then the {@code hiddenTests}, which win over a file of the same name.
 * Answered by GradeFinished.
 */
public record GradeCode(UUID gradeId, String institutionId, String image, String archiveKey, boolean fromStarter,
		Map<String, String> solution, Map<String, String> hiddenTests, int timeoutSeconds) implements RunnerCommand {

	@Override
	public String route() {
		return Messaging.RUN;
	}

}
