package com.proctorlab.platform.workspace;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.CandidatesInvited;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;

/**
 * A session of an exam with a coding task cannot have more candidates than workspaces can exist at
 * once: they would never all fit. Inviting past that is refused (the invitation is cancelled, as this
 * listener runs inside the transaction that adds the candidates). Several sessions at the same time
 * are checked when their workspaces are started.
 */
@Component
class CapacityGuard {

	private final ExamSessionService sessions;

	private final WorkspaceProperties properties;

	CapacityGuard(ExamSessionService sessions, WorkspaceProperties properties) {
		this.sessions = sessions;
		this.properties = properties;
	}

	@EventListener
	void on(CandidatesInvited invitation) {
		var roster = sessions.roster(invitation.sessionId());
		boolean coding = roster.exam().items().stream().map(ExamSnapshot.Item::content).anyMatch(Coding.class::isInstance);
		int invited = roster.candidateEmails().size();
		if (coding && invited > properties.capacity()) {
			throw ProblemException.conflict("Too many candidates for the workspaces",
					"This exam has a coding task and each candidate needs a workspace, but at most " + properties.capacity()
							+ " can exist at once, and this session would have " + invited + " candidates. Invite fewer, or split them into several sessions.");
		}
	}

}
