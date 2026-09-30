package com.proctorlab.platform.attempt;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * What the Secure Client's system check found on the candidate's computer. It is stored with the
 * attempt, and re-checked by the server before the attempt starts.
 */
public record DeviceReport(
		@NotBlank @Size(max = 40) String clientVersion,
		@NotBlank @Size(max = 200) String os,
		@Min(0) int displays,
		@NotNull @Size(max = 100) List<@Size(max = 200) String> blockedApps,
		boolean virtualMachine,
		boolean virtualCamera,
		boolean camera,
		boolean microphone) {

	/** One sentence per problem, written for the candidate. Empty when the computer is ready. */
	public List<String> problems() {
		List<String> problems = new ArrayList<>();
		if (displays != 1) {
			problems.add(displays == 0 ? "No display was detected." : "Disconnect every screen except one (" + displays + " detected).");
		}
		if (!blockedApps.isEmpty()) {
			problems.add("Close these programs: " + String.join(", ", blockedApps) + ".");
		}
		if (virtualMachine) {
			problems.add("Exams cannot run inside a virtual machine.");
		}
		if (virtualCamera) {
			problems.add("Use a real camera, not a virtual one.");
		}
		if (!camera) {
			problems.add("Connect a camera and allow ProctorLab to use it.");
		}
		if (!microphone) {
			problems.add("Connect a microphone and allow ProctorLab to use it.");
		}
		return problems;
	}

}
