package com.proctorlab.platform.exam;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/**
 * A coding task: the candidate works in a workspace made from the teacher's environment. The work
 * is the workspace itself, so there is no answer to select. {@code image} is filled in when a
 * session is scheduled: it pins the environment's latest successful build, so a later rebuild never
 * changes a session that was already scheduled.
 */
public record Coding(
		@NotBlank @Size(max = 4000) String prompt,
		@NotNull UUID environmentId,
		@Nullable String image) implements ItemContent {
}
