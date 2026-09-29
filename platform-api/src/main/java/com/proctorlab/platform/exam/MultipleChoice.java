package com.proctorlab.platform.exam;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A multiple-choice question with one or several correct options. */
public record MultipleChoice(
		@NotBlank @Size(max = 2000) String prompt,
		@NotNull @Size(min = 2, max = 10) List<@Valid Option> options,
		boolean multipleAnswers) implements ItemContent {

	public record Option(
			@NotBlank @Size(max = 20) String id,
			@NotBlank @Size(max = 1000) String text,
			boolean correct) {
	}

	@JsonIgnore
	@AssertTrue(message = "must have exactly one correct option, or at least one when multiple answers are allowed")
	public boolean isAnswerKeyValid() {
		if (options == null) {
			return true;
		}
		long correct = options.stream().filter(Option::correct).count();
		return multipleAnswers ? correct >= 1 : correct == 1;
	}

	@JsonIgnore
	@AssertTrue(message = "option ids must be unique")
	public boolean isOptionIdsUnique() {
		return options == null || options.stream().map(Option::id).distinct().count() == options.size();
	}

}
