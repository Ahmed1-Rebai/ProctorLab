package com.proctorlab.platform.workspace;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.contracts.ProvisionWorkspace;
import com.proctorlab.contracts.RunCode;
import com.proctorlab.contracts.RunKind;
import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.attempt.AttemptService.AttemptInfo;
import com.proctorlab.platform.attempt.AttemptStatus;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;
import com.proctorlab.platform.workspace.WorkspaceApi.Capacity;
import com.proctorlab.platform.workspace.WorkspaceApi.PrewarmView;
import com.proctorlab.platform.workspace.WorkspaceApi.RunDetails;
import com.proctorlab.platform.workspace.WorkspaceApi.RunStatus;
import com.proctorlab.platform.workspace.WorkspaceApi.RunView;
import com.proctorlab.platform.workspace.WorkspaceApi.SessionWorkspaces;
import com.proctorlab.platform.workspace.WorkspaceApi.WorkspaceStatus;
import com.proctorlab.platform.workspace.WorkspaceApi.WorkspaceToken;
import com.proctorlab.platform.workspace.WorkspaceApi.WorkspaceView;

/**
 * A candidate's workspace and runs, and a teacher's pre-warming. The container work is done by the
 * Runner Node: this service records what it asked for and sends the commands (they leave through the
 * outbox, after the transaction commits).
 *
 * <p>Resources are shared on purpose. A workspace is only an editor (a light container); each Run
 * executes in a sandbox of the runner's pool, which has a few slots for everyone. A candidate has one
 * run at a time, and a full queue is refused instead of growing without limit.
 */
@Service
@Transactional
public class WorkspaceService {

	/** Capacity changes (pre-warming, provisioning) are decided one at a time. */
	private static final long CAPACITY_LOCK = 7_210_001L;

	static final String ACTIVE = "'PROVISIONING', 'WARM', 'READY', 'FREEZING'";

	private record Row(UUID id, String institutionId, UUID environmentId, String image, @Nullable UUID attemptId,
			WorkspaceStatus status, @Nullable String error, @Nullable Instant snapshotAt) {
	}

	private final JdbcClient jdbc;

	private final AttemptService attempts;

	private final ExamSessionService sessions;

	private final WorkspaceTokens tokens;

	private final WorkspaceProperties properties;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	WorkspaceService(JdbcClient jdbc, AttemptService attempts, ExamSessionService sessions, WorkspaceTokens tokens,
			WorkspaceProperties properties, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.attempts = attempts;
		this.sessions = sessions;
		this.tokens = tokens;
		this.properties = properties;
		this.events = events;
		this.clock = clock;
	}

	// ── The candidate's workspace ────────────────────────────────────────

	@Transactional(readOnly = true)
	public WorkspaceView workspaceOf(UUID attemptId) {
		attempts.mine(attemptId);
		return view(row(attemptId).orElseThrow(() -> new NotFoundException("No workspace yet", "Open the workspace to start it.")));
	}

	/** Gives the attempt its workspace (a pre-warmed one when there is one) and starts it otherwise. Safe to repeat. */
	public WorkspaceView open(UUID attemptId) {
		AttemptInfo attempt = running(attemptId);
		Optional<Row> existing = row(attemptId);
		if (existing.isPresent() && existing.get().status() != WorkspaceStatus.FAILED) {
			return view(existing.get());
		}
		Coding coding = codingOf(attempt);
		String institution = institution();
		jdbc.sql("select pg_advisory_xact_lock(:lock)").param("lock", CAPACITY_LOCK).query().singleValue();
		Instant now = clock.instant();
		// A failed workspace is replaced by a new one (the candidate pressed "Try again").
		jdbc.sql("delete from workspaces where attempt_id = :attempt and status = 'FAILED'").param("attempt", attemptId).update();
		Optional<UUID> warm = jdbc.sql("""
				update workspaces set attempt_id = :attempt, status = 'READY', assigned_at = :now
				where id = (select id from workspaces
				            where status = 'WARM' and attempt_id is null and institution_id = :institution and image = :image
				            order by created_at limit 1 for update skip locked)
				returning id
				""")
			.param("attempt", attemptId).param("now", Timestamp.from(now)).param("institution", institution).param("image", coding.image())
			.query(UUID.class).optional();
		if (warm.isEmpty()) {
			Capacity capacity = capacity();
			if (capacity.used() >= capacity.limit()) {
				throw ProblemException.unavailable("No workspace available",
						"All " + capacity.limit() + " workspaces are in use. Try again in a minute, or tell your proctor.");
			}
			UUID id = UUID.randomUUID();
			jdbc.sql("""
					insert into workspaces (id, institution_id, environment_id, image, attempt_id, status, created_at, assigned_at)
					values (:id, :institution, :environment, :image, :attempt, 'PROVISIONING', :now, :now)
					""")
				.param("id", id).param("institution", institution).param("environment", coding.environmentId())
				.param("image", coding.image()).param("attempt", attemptId).param("now", Timestamp.from(now)).update();
			events.publishEvent(new ProvisionWorkspace(id, institution, coding.image()));
		}
		return view(row(attemptId).orElseThrow());
	}

	/** A token to open the workspace through the gateway; it expires with the attempt. */
	public WorkspaceToken token(UUID attemptId) {
		AttemptInfo attempt = running(attemptId);
		Row workspace = row(attemptId).filter(w -> w.status() == WorkspaceStatus.READY)
			.orElseThrow(() -> ProblemException.conflict("Workspace not ready", "Your workspace is not ready yet."));
		Instant now = clock.instant();
		Instant expires = now.plus(properties.tokenLifetime());
		if (attempt.deadline() != null && attempt.deadline().isBefore(expires)) {
			expires = attempt.deadline();
		}
		return new WorkspaceToken(tokens.issue(CurrentUser.id(), workspace.id(), expires), path(workspace.id()), expires);
	}

	// ── Runs ─────────────────────────────────────────────────────────────

	/**
	 * Queues a run in the shared pool. The candidate has one run at a time, and a short pause between
	 * two; when too many runs are waiting, the request is refused.
	 */
	public RunView run(UUID attemptId, RunKind kind) {
		running(attemptId);
		Row workspace = row(attemptId).filter(w -> w.status() == WorkspaceStatus.READY)
			.orElseThrow(() -> ProblemException.conflict("Workspace not ready", "Open your workspace before running code."));
		// One request at a time per workspace: the checks below and the insert must not interleave.
		jdbc.sql("select id from workspaces where id = :id for update").param("id", workspace.id()).query(UUID.class).single();
		Instant now = clock.instant();
		int open = jdbc.sql("select count(*) from workspace_runs where attempt_id = :attempt and status in ('QUEUED', 'RUNNING')")
			.param("attempt", attemptId).query(Integer.class).single();
		if (open > 0) {
			throw ProblemException.conflict("A run is already in progress", "Wait for it to finish; your next run can start right after.");
		}
		Optional<Instant> last = jdbc.sql("select max(coalesce(finished_at, queued_at)) from workspace_runs where attempt_id = :attempt")
			.param("attempt", attemptId).query((rs, n) -> Optional.ofNullable(rs.getTimestamp(1)).map(Timestamp::toInstant)).single();
		if (last.isPresent() && last.get().plus(properties.runCooldown()).isAfter(now)) {
			throw ProblemException.tooManyRequests("Slow down", "Wait a moment between two runs.");
		}
		int queued = jdbc.sql("select count(*) from workspace_runs where status = 'QUEUED'").query(Integer.class).single();
		if (queued >= properties.runQueueLimit()) {
			throw ProblemException.unavailable("The run queue is full", "Many candidates are running code. Try again in a few seconds.");
		}
		UUID runId = UUID.randomUUID();
		jdbc.sql("""
				insert into workspace_runs (id, institution_id, attempt_id, workspace_id, kind, status, queued_at)
				values (:id, :institution, :attempt, :workspace, :kind, 'QUEUED', :now)
				""")
			.param("id", runId).param("institution", workspace.institutionId()).param("attempt", attemptId)
			.param("workspace", workspace.id()).param("kind", kind.name()).param("now", Timestamp.from(now)).update();
		events.publishEvent(new RunCode(runId, workspace.id(), workspace.institutionId(), workspace.image(), kind,
				(int) properties.runTimeout().toSeconds()));
		return new RunView(runId, kind, RunStatus.QUEUED, now, null, null, null, false, null, null, null);
	}

	@Transactional(readOnly = true)
	public List<RunView> runs(UUID attemptId) {
		attempts.mine(attemptId);
		return jdbc.sql(RUNS + " where attempt_id = :attempt order by queued_at desc limit 20")
			.param("attempt", attemptId).query((rs, n) -> runView(rs)).list();
	}

	@Transactional(readOnly = true)
	public RunDetails run(UUID attemptId, UUID runId) {
		attempts.mine(attemptId);
		return jdbc.sql(RUNS.replace(" from workspace_runs", ", output from workspace_runs") + " where attempt_id = :attempt and id = :id")
			.param("attempt", attemptId).param("id", runId)
			.query((rs, n) -> new RunDetails(runView(rs), rs.getString("output"))).optional()
			.orElseThrow(() -> new NotFoundException("Run not found", "No run " + runId + " in this attempt."));
	}

	// ── Pre-warming (staff) ──────────────────────────────────────────────

	@Transactional(readOnly = true)
	public SessionWorkspaces forSession(UUID sessionId) {
		var roster = sessions.roster(sessionId);
		Optional<Coding> coding = codingOf(roster.exam());
		Capacity capacity = capacity();
		if (coding.isEmpty()) {
			return new SessionWorkspaces(false, null, roster.candidateEmails().size(), 0, 0, 0, 0, 0, capacity, null);
		}
		String institution = institution();
		String image = coding.get().image();
		int warm = count("status = 'WARM' and attempt_id is null and institution_id = :institution and image = :image", institution, image);
		int provisioning = count("status = 'PROVISIONING' and attempt_id is null and institution_id = :institution and image = :image", institution, image);
		var perStatus = jdbc.sql("""
				select w.status, count(*) from workspaces w join attempts a on a.id = w.attempt_id
				where a.session_id = :session group by w.status
				""")
			.param("session", sessionId).query((rs, n) -> java.util.Map.entry(rs.getString(1), rs.getInt(2))).list();
		int inUse = perStatus.stream().filter(e -> List.of("PROVISIONING", "READY", "FREEZING").contains(e.getKey())).mapToInt(java.util.Map.Entry::getValue).sum();
		int frozen = perStatus.stream().filter(e -> e.getKey().equals("FROZEN")).mapToInt(java.util.Map.Entry::getValue).sum();
		int failed = perStatus.stream().filter(e -> e.getKey().equals("FAILED")).mapToInt(java.util.Map.Entry::getValue).sum();
		Instant prewarmedAt = jdbc.sql("select requested_at from workspace_prewarms where session_id = :session")
			.param("session", sessionId).query((rs, n) -> rs.getTimestamp(1).toInstant()).optional().orElse(null);
		return new SessionWorkspaces(true, image, roster.candidateEmails().size(), warm, provisioning, inUse, frozen, failed, capacity, prewarmedAt);
	}

	/**
	 * Starts workspaces ahead of the session, one for each invited candidate that has none yet, so
	 * candidates get theirs instantly. Refused when they do not all fit in the capacity. Safe to repeat: it tops up.
	 */
	public PrewarmView prewarm(UUID sessionId) {
		var roster = sessions.roster(sessionId);
		Coding coding = codingOf(roster.exam())
			.orElseThrow(() -> ProblemException.conflict("No coding task", "This session's exam has no coding task, so there is nothing to pre-warm."));
		return prewarm(institution(), sessionId, coding, roster.candidateEmails().size(), false);
	}

	/** For the pre-warm job, which has no signed-in user: the institution is given. */
	PrewarmView prewarm(String institution, UUID sessionId, Coding coding, int candidates, boolean automatic) {
		jdbc.sql("select pg_advisory_xact_lock(:lock)").param("lock", CAPACITY_LOCK).query().singleValue();
		int assigned = jdbc.sql("""
				select count(*) from workspaces w join attempts a on a.id = w.attempt_id
				where a.session_id = :session and w.status not in ('FAILED', 'REMOVED')
				""")
			.param("session", sessionId).query(Integer.class).single();
		int needed = Math.max(0, candidates - assigned);
		int waiting = count("status in ('WARM', 'PROVISIONING') and attempt_id is null and institution_id = :institution and image = :image",
				institution, coding.image());
		int missing = Math.max(0, needed - waiting);
		Capacity capacity = capacity();
		int free = Math.max(0, capacity.limit() - capacity.used());
		if (missing > free && !automatic) {
			throw ProblemException.conflict("Not enough capacity", "This session needs " + missing + " more workspaces but only " + free
					+ " are free (limit " + capacity.limit() + "). Free some, or invite fewer candidates.");
		}
		int created = Math.min(missing, free);
		Instant now = clock.instant();
		for (int i = 0; i < created; i++) {
			UUID id = UUID.randomUUID();
			jdbc.sql("""
					insert into workspaces (id, institution_id, environment_id, image, status, created_at)
					values (:id, :institution, :environment, :image, 'PROVISIONING', :now)
					""")
				.param("id", id).param("institution", institution).param("environment", coding.environmentId())
				.param("image", coding.image()).param("now", Timestamp.from(now)).update();
			events.publishEvent(new ProvisionWorkspace(id, institution, coding.image()));
		}
		jdbc.sql("""
				insert into workspace_prewarms (session_id, institution_id, requested, created, automatic, requested_at)
				values (:session, :institution, :requested, :created, :automatic, :now)
				on conflict (session_id) do update set requested = excluded.requested, created = workspace_prewarms.created + excluded.created,
				                                       requested_at = excluded.requested_at
				""")
			.param("session", sessionId).param("institution", institution).param("requested", needed).param("created", created)
			.param("automatic", automatic).param("now", Timestamp.from(now)).update();
		return new PrewarmView(needed, waiting, created, new Capacity(capacity.limit(), capacity.used() + created));
	}

	@Transactional(readOnly = true)
	public Capacity capacity() {
		int used = jdbc.sql("select count(*) from workspaces where status in (" + ACTIVE + ")").query(Integer.class).single();
		return new Capacity(properties.capacity(), used);
	}

	// ── Helpers ──────────────────────────────────────────────────────────

	/** The candidate's own attempt, still running. */
	private AttemptInfo running(UUID attemptId) {
		AttemptInfo attempt = attempts.mine(attemptId);
		if (attempt.status() != AttemptStatus.IN_PROGRESS || (attempt.deadline() != null && !attempt.deadline().isAfter(clock.instant()))) {
			throw ProblemException.conflict("Exam is not running", "The workspace is only open while the exam is running.");
		}
		return attempt;
	}

	private Coding codingOf(AttemptInfo attempt) {
		return codingOf(sessions.roster(attempt.sessionId()).exam())
			.orElseThrow(() -> ProblemException.conflict("No coding task", "This exam has no coding task, so there is no workspace."));
	}

	private static Optional<Coding> codingOf(ExamSnapshot exam) {
		return exam.items().stream().map(ExamSnapshot.Item::content).filter(Coding.class::isInstance).map(Coding.class::cast)
			.filter(coding -> coding.image() != null).findFirst();
	}

	private int count(String where, String institution, String image) {
		return jdbc.sql("select count(*) from workspaces where " + where)
			.param("institution", institution).param("image", image).query(Integer.class).single();
	}

	private static String institution() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

	private Optional<Row> row(UUID attemptId) {
		return jdbc.sql("""
				select id, institution_id, environment_id, image, attempt_id, status, error, snapshot_at
				from workspaces where attempt_id = :attempt
				""")
			.param("attempt", attemptId).query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("institution_id"),
					rs.getObject("environment_id", UUID.class), rs.getString("image"), rs.getObject("attempt_id", UUID.class),
					WorkspaceStatus.valueOf(rs.getString("status")), rs.getString("error"),
					rs.getTimestamp("snapshot_at") == null ? null : rs.getTimestamp("snapshot_at").toInstant()))
			.optional();
	}

	private static String path(UUID workspaceId) {
		return "/workspaces/" + workspaceId + "/";
	}

	private static WorkspaceView view(Row row) {
		return new WorkspaceView(row.id(), row.status(), row.status() == WorkspaceStatus.READY ? path(row.id()) : null, row.error(), row.snapshotAt());
	}

	private static final String RUNS = """
			select id, kind, status, queued_at, started_at, finished_at, exit_code, truncated, error from workspace_runs
			""";

	private static RunView runView(ResultSet rs) throws SQLException {
		Instant queued = rs.getTimestamp("queued_at").toInstant();
		Instant started = rs.getTimestamp("started_at") == null ? null : rs.getTimestamp("started_at").toInstant();
		Instant finished = rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant();
		int exit = rs.getInt("exit_code");
		return new RunView(rs.getObject("id", UUID.class), RunKind.valueOf(rs.getString("kind")), RunStatus.valueOf(rs.getString("status")),
				queued, started, finished, rs.wasNull() ? null : exit, rs.getBoolean("truncated"), rs.getString("error"),
				started == null ? null : Duration.between(queued, started).toMillis(),
				started == null || finished == null ? null : Duration.between(started, finished).toMillis());
	}

}
