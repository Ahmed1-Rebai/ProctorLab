package com.proctorlab.platform.grading;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.GradeCode;
import com.proctorlab.contracts.GradeFinished;
import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.TestResult;
import com.proctorlab.platform.attempt.AttemptScores;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.environment.EnvironmentCatalog;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamApi.ItemView;
import com.proctorlab.platform.exam.ExamService;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.grading.GradingApi.GradingKind;
import com.proctorlab.platform.grading.GradingApi.GradingStatus;
import com.proctorlab.platform.grading.GradingApi.GradingView;
import com.proctorlab.platform.grading.GradingApi.ReferenceCheckView;
import com.proctorlab.platform.grading.GradingApi.RejudgeView;
import com.proctorlab.platform.grading.GradingApi.TestStatus;
import com.proctorlab.platform.grading.GradingApi.TestView;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/**
 * Grades coding tasks with the teacher's hidden tests. Teachers check the tests against their
 * reference solution before the exam, and ask for a rejudge after fixing a test; the grading of a
 * finished exam starts by itself. The runner does the work (the command leaves through the outbox)
 * and reports the JUnit results, which become the points: the task's points times the share of
 * hidden tests that passed.
 */
@Service
@Transactional
public class GradingService {

	private static final Logger log = LoggerFactory.getLogger(GradingService.class);

	private final GradingStore store;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ApplicationEventPublisher events;

	private final AttemptScores scores;

	private final GradingProperties properties;

	private final EnvironmentCatalog environments;

	private final ExamService exams;

	private final ExamSessionService sessions;

	private final Clock clock;

	private final Timer gradingTime;

	GradingService(GradingStore store, JdbcClient jdbc, JsonMapper json, ApplicationEventPublisher events, AttemptScores scores,
			GradingProperties properties, EnvironmentCatalog environments, ExamService exams, ExamSessionService sessions, Clock clock,
			MeterRegistry meters) {
		this.store = store;
		this.jdbc = jdbc;
		this.json = json;
		this.events = events;
		this.scores = scores;
		this.properties = properties;
		this.environments = environments;
		this.exams = exams;
		this.sessions = sessions;
		this.clock = clock;
		this.gradingTime = Timer.builder("proctorlab.grading.duration").description("From a grading being asked for to its result")
			.publishPercentileHistogram().register(meters);
	}

	// ── Before the exam: the hidden tests against the reference solution ──

	/** Runs the task's hidden tests against its reference solution, in the pool. */
	public GradingView checkReference(UUID examId, UUID itemId) {
		Coding coding = codingOf(examId, itemId);
		if (coding.solution().isEmpty()) {
			throw ProblemException.conflict("No reference solution", "Add the files of a solution: the hidden tests are checked against it.");
		}
		String image = environments.latestBuilt(coding.environmentId())
			.orElseThrow(() -> ProblemException.conflict("Environment not ready", "The task's environment has no successful build."))
			.image();
		String institution = institution();
		UUID id = store.queue(GradingKind.REFERENCE, institution, examId, itemId, null, Fingerprints.of(image, coding.hiddenTests(), coding.solution()),
				null, BigDecimal.ZERO, CurrentUser.id(), clock.instant());
		events.publishEvent(new GradeCode(id, institution, image, null, true, coding.solution(), coding.hiddenTests(), seconds()));
		return store.view(store.find(id).orElseThrow());
	}

	@Transactional(readOnly = true)
	public ReferenceCheckView referenceCheck(UUID examId, UUID itemId) {
		Coding coding = codingOf(examId, itemId);
		Optional<GradingStore.Row> latest = store.latestReference(itemId, institution());
		if (latest.isEmpty()) {
			return new ReferenceCheckView(false, null);
		}
		String image = environments.latestBuilt(coding.environmentId()).map(EnvironmentCatalog.BuiltEnvironment::image).orElse(null);
		boolean current = image != null && latest.get().fingerprint().equals(Fingerprints.of(image, coding.hiddenTests(), coding.solution()));
		return new ReferenceCheckView(current, store.view(latest.get()));
	}

	/**
	 * Every coding task of the exam must have been checked, with the same hidden tests, solution and image,
	 * and all its tests must pass against the solution.
	 */
	void requireChecked(ExamSnapshot exam, String institution) {
		for (ExamSnapshot.Item item : exam.items()) {
			if (!(item.content() instanceof Coding coding) || coding.image() == null) {
				continue;
			}
			String name = "“" + abbreviate(coding.prompt()) + "”";
			if (coding.solution().isEmpty()) {
				throw ProblemException.conflict("No reference solution", "The coding task " + name + " has no reference solution, so its hidden tests cannot be checked.");
			}
			GradingStore.Row check = store.latestReference(item.id(), institution).orElseThrow(() -> ProblemException.conflict(
					"Check the hidden tests first", "Run the hidden tests of the coding task " + name + " against your solution before scheduling a session."));
			if (!check.fingerprint().equals(Fingerprints.of(coding.image(), coding.hiddenTests(), coding.solution()))) {
				throw ProblemException.conflict("The hidden tests changed",
						"The hidden tests, the solution or the environment of the coding task " + name + " changed since they were checked: check them again.");
			}
			if (check.status() == GradingStatus.QUEUED) {
				throw ProblemException.conflict("The check is still running", "Wait for the check of the coding task " + name + " to finish.");
			}
			if (check.status() == GradingStatus.ERROR) {
				throw ProblemException.conflict("The check could not run", "The check of the coding task " + name + " failed to run: " + check.error());
			}
			if (check.total() == null || check.total() == 0 || !check.total().equals(check.passed())) {
				throw ProblemException.conflict("The hidden tests fail against your solution", "Only " + (check.passed() == null ? 0 : check.passed()) + " of "
						+ (check.total() == null ? 0 : check.total()) + " hidden tests of the coding task " + name + " pass with your solution: fix them first.");
			}
		}
	}

	// ── After the exam: a candidate's work ──

	/** Grades a candidate's final workspace (a null key: they never had one, so there is nothing to grade). */
	UUID gradeAttempt(UUID attemptId, String institution, @Nullable String archiveKey, @Nullable String requestedBy) {
		Loaded loaded = load(attemptId, institution).orElse(null);
		if (loaded == null) {
			return null;
		}
		ExamSnapshot.Item item = loaded.item();
		Coding coding = (Coding) item.content();
		UUID id = store.queue(GradingKind.ATTEMPT, institution, null, item.id(), attemptId, Fingerprints.of(coding.image(), coding.hiddenTests(), coding.solution()),
				archiveKey, item.points(), requestedBy, clock.instant());
		if (archiveKey == null) {
			finish(store.find(id).orElseThrow(), Outcome.SUCCEEDED, List.of(), "The candidate never opened the workspace.", "Nothing was written: the workspace was never opened.");
		}
		else {
			// The solution is not sent: the candidate's sandbox only gets the hidden tests.
			events.publishEvent(new GradeCode(id, institution, coding.image(), archiveKey, false, Map.of(), coding.hiddenTests(), seconds()));
		}
		return id;
	}

	/** After the freeze: the final archive is in the storage. */
	void gradeArchived(com.proctorlab.platform.workspace.WorkspaceArchived archived) {
		gradeAttempt(archived.attemptId(), archived.institutionId(), archived.key(), null);
	}

	/** Grades again every candidate of the session, with the hidden tests the exam has now. */
	public RejudgeView rejudgeSession(UUID sessionId) {
		sessions.details(sessionId); // this institution's session, or not found
		String institution = institution();
		ExamSnapshot refreshed = sessions.refreshHiddenTests(sessionId);
		requireChecked(refreshed, institution);
		int queued = 0;
		for (Candidate candidate : candidates(sessionId, institution)) {
			queued += regrade(candidate) ? 1 : 0;
		}
		log.info("Rejudge of session {}: {} gradings queued", sessionId, queued);
		return new RejudgeView(queued);
	}

	/** Grades one candidate again (for example after the runner failed), with the session's current hidden tests. */
	public RejudgeView rejudgeAttempt(UUID attemptId) {
		String institution = institution();
		UUID sessionId = jdbc.sql("select session_id from attempts where id = :id and institution_id = :institution")
			.param("id", attemptId).param("institution", institution).query(UUID.class).optional()
			.orElseThrow(() -> new NotFoundException("Attempt not found", "No attempt with id " + attemptId + "."));
		return new RejudgeView(candidates(sessionId, institution).stream().filter(c -> c.attemptId().equals(attemptId)).mapToInt(c -> regrade(c) ? 1 : 0).sum());
	}

	private boolean regrade(Candidate candidate) {
		if (candidate.workspaceId() == null || "FAILED".equals(candidate.workspaceStatus()) || "REMOVED".equals(candidate.workspaceStatus())) {
			return gradeAttempt(candidate.attemptId(), candidate.institutionId(), null, CurrentUser.id()) != null;
		}
		if ("FROZEN".equals(candidate.workspaceStatus()) && candidate.archiveKey() != null) {
			return gradeAttempt(candidate.attemptId(), candidate.institutionId(), candidate.archiveKey(), CurrentUser.id()) != null;
		}
		return false; // still being frozen: its grading starts by itself when the archive is stored
	}

	private record Candidate(UUID attemptId, String institutionId, @Nullable UUID workspaceId, @Nullable String workspaceStatus, @Nullable String archiveKey) {
	}

	/** The session's candidates whose exam is over (submitted, ended, or past the deadline), with their workspace. */
	private List<Candidate> candidates(UUID sessionId, String institution) {
		return jdbc.sql("""
				select a.id, a.institution_id, w.id as workspace_id, w.status as workspace_status, w.snapshot_key
				from attempts a left join workspaces w on w.attempt_id = a.id
				where a.session_id = :session and a.institution_id = :institution
				  and (a.status in ('SUBMITTED', 'TERMINATED') or (a.status = 'IN_PROGRESS' and a.deadline <= :now))
				""")
			.param("session", sessionId).param("institution", institution).param("now", Timestamp.from(clock.instant()))
			.query((rs, n) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("institution_id"), rs.getObject("workspace_id", UUID.class),
					rs.getString("workspace_status"), rs.getString("snapshot_key")))
			.list();
	}

	// ── What the runner reports ──

	void onFinished(GradeFinished finished) {
		GradingStore.Row row = store.find(finished.gradeId()).filter(r -> r.institutionId().equals(finished.institutionId())).orElse(null);
		if (row == null || row.status() != GradingStatus.QUEUED) {
			return; // unknown, or reported twice
		}
		String error = switch (finished.outcome()) {
			case SUCCEEDED -> null;
			case TIMED_OUT -> finished.error() == null ? "The tests took too long and were stopped." : finished.error();
			case OUT_OF_MEMORY -> "The tests used too much memory and were stopped.";
			default -> finished.error() == null ? "The grading could not run." : finished.error();
		};
		finish(row, finished.outcome(), finished.tests(), finished.log() == null ? "" : finished.log(), error);
	}

	/**
	 * Records the outcome. A runner failure (ERROR) judges nothing; a build that fails, a test that hangs
	 * or a program that uses too much memory is the candidate's: the tests that did not run count as failed.
	 */
	private void finish(GradingStore.Row row, Outcome outcome, List<TestResult> reported, String logText, @Nullable String error) {
		Instant now = clock.instant();
		if (outcome == Outcome.ERROR || outcome == Outcome.FAILED) {
			store.complete(row.id(), GradingStatus.ERROR, null, null, null, error == null ? "The grading could not run." : error, logText, now, List.of());
			return;
		}
		List<TestView> tests = new ArrayList<>(reported.stream().map(GradingService::view).toList());
		if (row.kind() == GradingKind.ATTEMPT) {
			List<String> expected = expectedTests(row);
			String why = error != null ? error : "The project did not build, or the test did not run.";
			if (tests.isEmpty()) {
				tests.addAll(expected.stream().map(name -> new TestView(name, null, TestStatus.FAILED, why, null)).toList());
			}
			else {
				List<String> ran = tests.stream().map(TestView::name).toList();
				expected.stream().filter(name -> !ran.contains(name))
					.forEach(name -> tests.add(new TestView(name, null, TestStatus.FAILED, "The test did not run.", null)));
			}
		}
		int total = (int) tests.stream().filter(test -> test.status() != TestStatus.SKIPPED).count();
		int passed = (int) tests.stream().filter(test -> test.status() == TestStatus.PASSED).count();
		BigDecimal points = row.kind() == GradingKind.ATTEMPT && total > 0 && row.maxPoints() != null
				? row.maxPoints().multiply(BigDecimal.valueOf(passed)).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP)
				: BigDecimal.ZERO.setScale(2);
		if (!store.complete(row.id(), GradingStatus.GRADED, passed, total, points, error, logText, now, tests)) {
			return;
		}
		gradingTime.record(java.time.Duration.between(row.queuedAt(), now));
		if (row.kind() == GradingKind.ATTEMPT && !store.supersededByNewer(row)) {
			scores.awardCoding(row.attemptId(), row.institutionId(), points);
		}
	}

	/** The names of the tests of the task's latest reference check: what a full run has. */
	private List<String> expectedTests(GradingStore.Row row) {
		return store.latestReference(row.itemId(), row.institutionId())
			.filter(check -> check.status() == GradingStatus.GRADED)
			.map(check -> store.tests(check.id()).stream().filter(test -> test.status() != TestStatus.SKIPPED).map(TestView::name).toList())
			.orElse(List.of());
	}

	private static TestView view(TestResult test) {
		return new TestView(test.name(), test.suite(), TestStatus.valueOf(test.status().name()), test.message(), test.seconds());
	}

	// ── Jobs ──

	/** Candidates whose exam is over and whose work was never graded: no workspace to grade, or an archive whose event was lost. */
	int gradeUngraded() {
		Timestamp now = Timestamp.from(clock.instant());
		record Waiting(UUID attemptId, String institutionId, @Nullable String archiveKey) {
		}
		List<Waiting> waiting = jdbc.sql("""
				select a.id, a.institution_id, case when w.status = 'FROZEN' then w.snapshot_key end as key
				from attempts a
				join exam_sessions s on s.id = a.session_id
				left join workspaces w on w.attempt_id = a.id
				where s.exam_snapshot @> '{"items": [{"content": {"type": "CODING"}}]}'
				  and (a.status in ('SUBMITTED', 'TERMINATED') or (a.status = 'IN_PROGRESS' and a.deadline <= :now))
				  and (w.id is null or w.status in ('FAILED', 'REMOVED') or (w.status = 'FROZEN' and w.snapshot_key is not null))
				  and not exists (select 1 from gradings g where g.attempt_id = a.id and g.kind = 'ATTEMPT')
				""")
			.param("now", now)
			.query((rs, n) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
		int queued = 0;
		for (Waiting candidate : waiting) {
			queued += gradeAttempt(candidate.attemptId(), candidate.institutionId(), candidate.archiveKey(), null) != null ? 1 : 0;
		}
		return queued;
	}

	/** A grading the runner never answered must not wait for ever: it is marked as failed to run, and can be asked again. */
	int expireStuck() {
		Instant now = clock.instant();
		int expired = 0;
		for (UUID id : store.queuedBefore(now.minus(properties.timeout()).minus(properties.queueAllowance()))) {
			expired += store.complete(id, GradingStatus.ERROR, null, null, null, "The runner did not answer.", "", now, List.of()) ? 1 : 0;
		}
		return expired;
	}

	// ── Helpers ──

	private record Loaded(UUID sessionId, ExamSnapshot.Item item) {
	}

	/** The session's exam as it was scheduled, and its coding task; empty when the attempt has none. */
	private Optional<Loaded> load(UUID attemptId, String institution) {
		return jdbc.sql("""
				select a.session_id, s.exam_snapshot::text from attempts a join exam_sessions s on s.id = a.session_id
				where a.id = :id and a.institution_id = :institution
				""")
			.param("id", attemptId).param("institution", institution)
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getString(2))).optional()
			.flatMap(entry -> {
				try {
					return json.readValue(entry.getValue(), ExamSnapshot.class).items().stream()
						.filter(item -> item.content() instanceof Coding coding && coding.image() != null).findFirst()
						.map(item -> new Loaded(entry.getKey(), item));
				}
				catch (JacksonException e) {
					log.warn("The exam of attempt {} could not be read: {}", attemptId, e.getMessage());
					return Optional.empty();
				}
			});
	}

	private Coding codingOf(UUID examId, UUID itemId) {
		ItemView item = exams.get(examId).items().stream().filter(i -> i.id().equals(itemId)).findFirst()
			.orElseThrow(() -> new NotFoundException("Question not found", "No question with id " + itemId + " in this exam."));
		if (!(item.content() instanceof Coding coding)) {
			throw ProblemException.conflict("Not a coding task", "Only coding tasks have hidden tests.");
		}
		return coding;
	}

	private int seconds() {
		return (int) properties.timeout().toSeconds();
	}

	private static String institution() {
		return CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new);
	}

	private static String abbreviate(String text) {
		String single = text.strip().replaceAll("\\s+", " ");
		return single.length() > 60 ? single.substring(0, 57) + "…" : single;
	}

}
