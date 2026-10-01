package com.proctorlab.platform.environment;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.proctorlab.contracts.Template;

/** JSON shapes of the environments API. */
public final class EnvironmentApi {

	private EnvironmentApi() {
	}

	public enum BuildStatus {
		QUEUED, RUNNING, SUCCEEDED, FAILED
	}

	/** A template, with the files a teacher may replace and their starting content. */
	public record TemplateView(Template template, String label, String description, Map<String, String> editableFiles,
			Map<String, String> exampleHiddenTests, Map<String, String> exampleSolution) {
	}

	public record EnvironmentRequest(
			@NotBlank @Size(max = 200) String name,
			@NotNull Template template,
			@NotNull @Size(max = 5) Map<@NotBlank String, @NotNull @Size(max = 100_000) String> files) {
	}

	public record BuildView(UUID id, int number, BuildStatus status, Instant requestedAt, @Nullable Instant finishedAt,
			@Nullable String image, @Nullable String digest, List<String> checks, @Nullable String error) {
	}

	public record EnvironmentSummary(UUID id, String name, Template template, Instant updatedAt, @Nullable BuildView latestBuild) {
	}

	public record EnvironmentDetails(UUID id, String name, Template template, Map<String, String> files, Instant updatedAt,
			List<BuildView> builds) {
	}

	/** A build and its output so far. */
	public record BuildDetails(BuildView build, String log) {
	}

}
