package com.proctorlab.platform.exam;

import java.util.UUID;

/**
 * Published, inside the transaction, just before a session is scheduled, with the exam as the session
 * will keep it. A listener that throws stops the scheduling (the grading module does, for a coding
 * task whose hidden tests were not checked against the reference solution).
 */
public record SessionScheduling(UUID examId, ExamSnapshot exam) {
}
