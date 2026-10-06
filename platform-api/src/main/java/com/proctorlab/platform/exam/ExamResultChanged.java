package com.proctorlab.platform.exam;

import java.util.UUID;

/** A teacher set or changed an exam's passing score or its certificate. */
public record ExamResultChanged(UUID examId, String institutionId) {
}
