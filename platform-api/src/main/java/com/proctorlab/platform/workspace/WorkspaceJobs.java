package com.proctorlab.platform.workspace;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.FreezeWorkspace;
import com.proctorlab.contracts.SnapshotWorkspace;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSnapshot;

/**
 * What keeps workspaces going without anyone asking: autosave every few minutes, freezing at the
 * deadline (or when the exam was submitted or ended), pre-warming before a session starts, and
 * cleaning up what got stuck. They work for every institution at once, so they read the tables
 * directly. Tests turn the schedule off and call them with a clock they control.
 *
 * <p>Each job is scheduled (and transactional) on its own: the commands they publish are only sent
 * when the transaction that records them commits, so a job must never be called from another job
 * of this class (that would bypass the transaction).
 */
@Component
public class WorkspaceJobs {

	private static final Logger log = LoggerFactory.getLogger(WorkspaceJobs.class);

	private record Ready(UUID id, String institutionId) {
	}

	private final JdbcClient jdbc;

	private final WorkspaceService workspaces;

	private final WorkspaceProperties properties;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	WorkspaceJobs(JdbcClient jdbc, WorkspaceService workspaces, WorkspaceProperties properties, ApplicationEventPublisher events,
			JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.workspaces = workspaces;
		this.properties = properties;
		this.events = events;
		this.json = json;
		this.clock = clock;
	}

	static String latestKey(UUID workspaceId) {
		return "workspaces/" + workspaceId + "/latest.tar.gz";
	}

	static String finalKey(UUID workspaceId) {
		return "workspaces/" + workspaceId + "/final.tar.gz";
	}

	/** Asks for a snapshot of every running workspace that was not saved for a while. */
	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int autosave() {
		Instant now = clock.instant();
		List<Ready> due = jdbc.sql("""
				update workspaces w set snapshot_requested_at = :now
				from attempts a
				where a.id = w.attempt_id and w.status = 'READY' and a.status = 'IN_PROGRESS' and a.deadline > :now
				  and coalesce(w.snapshot_requested_at, w.assigned_at, w.ready_at) <= :due
				returning w.id, w.institution_id
				""")
			.param("now", Timestamp.from(now)).param("due", Timestamp.from(now.minus(properties.autosaveInterval())))
			.query((rs, n) -> new Ready(rs.getObject(1, UUID.class), rs.getString(2))).list();
		due.forEach(w -> events.publishEvent(new SnapshotWorkspace(w.id(), w.institutionId(), latestKey(w.id()))));
		return due.size();
	}

	/**
	 * The deadline passed (or the attempt was submitted, or a proctor ended it): the runner pauses
	 * the workspace, archives it and removes it. The server's clock decides, whatever the candidate's
	 * computer says.
	 */
	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int freezeFinished() {
		Instant now = clock.instant();
		List<Ready> finished = jdbc.sql("""
				update workspaces w set status = 'FREEZING', freeze_attempts = w.freeze_attempts + 1, error = null
				from attempts a
				where a.id = w.attempt_id and w.status = 'READY' and w.freeze_attempts < :max
				  and (a.status in ('SUBMITTED', 'TERMINATED') or (a.status = 'IN_PROGRESS' and a.deadline <= :now))
				returning w.id, w.institution_id
				""")
			.param("now", Timestamp.from(now)).param("max", WorkspaceEvents.FREEZE_ATTEMPTS)
			.query((rs, n) -> new Ready(rs.getObject(1, UUID.class), rs.getString(2))).list();
		finished.forEach(w -> events.publishEvent(new FreezeWorkspace(w.id(), w.institutionId(), finalKey(w.id()))));
		// Out of attempts: give up (the container stays paused or running; an operator looks at it).
		jdbc.sql("""
				update workspaces w set status = 'FAILED', error = coalesce(w.error, 'The workspace could not be archived.')
				from attempts a
				where a.id = w.attempt_id and w.status = 'READY' and w.freeze_attempts >= :max
				  and (a.status in ('SUBMITTED', 'TERMINATED') or (a.status = 'IN_PROGRESS' and a.deadline <= :now))
				""")
			.param("now", Timestamp.from(now)).param("max", WorkspaceEvents.FREEZE_ATTEMPTS).update();
		return finished.size();
	}

	/** Starts workspaces for sessions about to begin: those with a coding task, within the lead time, not pre-warmed yet. */
	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int prewarmUpcomingSessions() {
		Instant now = clock.instant();
		record Upcoming(UUID id, String institutionId, String snapshot, int candidates) {
		}
		List<Upcoming> upcoming = jdbc.sql("""
				select s.id, s.institution_id, s.exam_snapshot::text,
				       (select count(*) from session_candidates c where c.session_id = s.id)
				from exam_sessions s
				where s.starts_at > :now and s.starts_at <= :soon
				  and s.exam_snapshot @> '{"items": [{"content": {"type": "CODING"}}]}'
				  and not exists (select 1 from workspace_prewarms p where p.session_id = s.id)
				""")
			.param("now", Timestamp.from(now)).param("soon", Timestamp.from(now.plus(properties.prewarmLead())))
			.query((rs, n) -> new Upcoming(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4))).list();
		int started = 0;
		for (Upcoming session : upcoming) {
			if (session.candidates() == 0) {
				continue; // nobody invited yet: look again at the next run
			}
			try {
				ExamSnapshot exam = json.readValue(session.snapshot(), ExamSnapshot.class);
				Coding coding = exam.items().stream().map(ExamSnapshot.Item::content).filter(Coding.class::isInstance)
					.map(Coding.class::cast).findFirst().orElse(null);
				if (coding != null && coding.image() != null) {
					started += workspaces.prewarm(session.institutionId(), session.id(), coding, session.candidates(), true).created();
					log.info("Pre-warmed workspaces for session {} ({} candidates)", session.id(), session.candidates());
				}
			}
			catch (JacksonException e) {
				log.warn("Session {}: its exam could not be read: {}", session.id(), e.getMessage());
			}
		}
		return started;
	}

	/** Pre-warmed workspaces nobody took are removed after a while (a session that did not happen). */
	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public int releaseUnusedWarm() {
		Instant now = clock.instant();
		List<Ready> unused = jdbc.sql("""
				update workspaces set status = 'REMOVED'
				where status = 'WARM' and attempt_id is null and ready_at <= :before
				returning id, institution_id
				""")
			.param("before", Timestamp.from(now.minus(properties.warmLifetime())))
			.query((rs, n) -> new Ready(rs.getObject(1, UUID.class), rs.getString(2))).list();
		unused.forEach(w -> events.publishEvent(new FreezeWorkspace(w.id(), w.institutionId(), null)));
		return unused.size();
	}

	/** A start or a run the runner never answered (it was down, or lost the message) must not stay pending for ever. */
	@Scheduled(fixedDelayString = "${proctorlab.workspaces.job-interval:5s}")
	@Transactional
	public void expireStuck() {
		Instant now = clock.instant();
		jdbc.sql("""
				update workspaces set status = 'FAILED', error = 'The workspace did not start in time.'
				where status = 'PROVISIONING' and created_at <= :before
				""")
			.param("before", Timestamp.from(now.minus(properties.provisionTimeout()))).update();
		jdbc.sql("""
				update workspace_runs set status = 'ERROR', error = 'The run was lost: the runner did not answer.', finished_at = :now
				where status in ('QUEUED', 'RUNNING') and queued_at <= :before
				""")
			.param("now", Timestamp.from(now))
			.param("before", Timestamp.from(now.minus(properties.runTimeout()).minus(properties.runQueueAllowance()))).update();
	}

}
