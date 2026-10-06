package com.proctorlab.platform.exam;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;

/**
 * What a candidate must score to pass, as a percentage of the exam's points ({@code passingScore}, none: no pass mark), and
 * whether passing candidates receive a certificate.
 */
public record ResultPolicy(@Nullable @Min(1) @Max(100) Integer passingScore, boolean certificate) {

	/** No pass mark, no certificate: exams created before the setting existed. */
	public static final ResultPolicy NONE = new ResultPolicy(null, false);

	@AssertTrue(message = "A certificate needs a passing score.")
	boolean isCertificateWithPassingScore() {
		return !certificate || passingScore != null;
	}

	/** Whether this percentage of the points passes. */
	public boolean passes(double percent) {
		return passingScore != null && percent + 1e-9 >= passingScore;
	}

}
