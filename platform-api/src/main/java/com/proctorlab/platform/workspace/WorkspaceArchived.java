package com.proctorlab.platform.workspace;

import java.util.UUID;

/**
 * Published when a candidate's workspace was frozen and its final archive stored under {@code key}
 * (in the object storage): the exam is over for that candidate and their work can be graded.
 */
public record WorkspaceArchived(UUID workspaceId, UUID attemptId, String institutionId, String key) {
}
