package com.proctorlab.platform.exam;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/**
 * A coding task: the candidate works in a workspace made from the teacher's environment. The work is
 * the workspace itself, so there is no answer to select; it is graded by the teacher's tests.
 *
 * <p>{@code hiddenTests} (file path in the project to content) are copied into a sandbox after the exam
 * and run against the candidate's files; candidates never see them. {@code solution} is the teacher's
 * reference solution: before an exam, the hidden tests run against it, and must all pass. {@code image}
 * is filled in when a session is scheduled: it pins the environment's latest successful build, so a
 * later rebuild never changes a session that was already scheduled.
 */
public record Coding(
		@NotBlank @Size(max = 4000) String prompt,
		@NotNull UUID environmentId,
		@Nullable String image,
		@NotEmpty @Size(max = 20) Map<@NotBlank @Size(max = 200) String, @NotNull @Size(max = 100_000) String> hiddenTests,
		@NotNull @Size(max = 40) Map<@NotBlank @Size(max = 200) String, @NotNull @Size(max = 100_000) String> solution,
		/** A picture shown with the task (see ExamImages), or none. */
		@Nullable UUID imageId) implements ItemContent {

	/** A file inside the project: relative, no "..", no backslash, no spaces. */
	private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.@+-]*(/[A-Za-z0-9_][A-Za-z0-9_.@+-]*)*");

	public Coding {
		hiddenTests = hiddenTests == null ? Map.of() : Map.copyOf(hiddenTests);
		solution = solution == null ? Map.of() : Map.copyOf(solution);
	}

	public Coding withImage(String image) {
		return new Coding(prompt, environmentId, image, hiddenTests, solution, imageId);
	}

	@JsonIgnore
	@AssertTrue(message = "file names must be paths inside the project, such as src/test/java/exam/HiddenTest.java")
	public boolean isFilePathsValid() {
		return hiddenTests.keySet().stream().allMatch(Coding::validPath) && solution.keySet().stream().allMatch(Coding::validPath);
	}

	private static boolean validPath(String path) {
		return PATH.matcher(path).matches() && !path.contains("..");
	}

}
