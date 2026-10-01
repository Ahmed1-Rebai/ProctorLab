package com.proctorlab.platform.grading;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.attempt.AttemptApi.CandidateStatus;
import com.proctorlab.platform.attempt.AttemptApi.ResultRow;
import com.proctorlab.platform.attempt.AttemptService;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.environment.EnvironmentCatalog;
import com.proctorlab.platform.exam.Coding;
import com.proctorlab.platform.exam.ExamSessionService;
import com.proctorlab.platform.exam.ExamSnapshot;
import com.proctorlab.platform.grading.GradingApi.FileChange;
import com.proctorlab.platform.grading.GradingApi.Gradebook;
import com.proctorlab.platform.grading.GradingApi.GradebookRow;
import com.proctorlab.platform.grading.GradingApi.GradingStatus;
import com.proctorlab.platform.grading.GradingApi.GradingView;
import com.proctorlab.platform.grading.GradingApi.Review;
import com.proctorlab.platform.grading.GradingApi.ReviewFile;
import com.proctorlab.platform.storage.ObjectStorage;

/**
 * What teachers read after the exam: a candidate's work against the starter project, and the
 * gradebook. Reading the results submits the attempts whose deadline passed, so these are not read-only.
 */
@Service
@Transactional
public class ReviewService {

	/** Not shown in the review: what tools generate, and what is not the candidate's work. */
	private static final Set<String> SKIPPED_FOLDERS = Set.of(".git", "node_modules", "target", "build", ".venv", "__pycache__", ".mvn", ".idea", ".vscode",
			".pytest_cache", ".gradle", "dist", "out");

	private static final long ARCHIVE_LIMIT = 30L * 1024 * 1024;

	private static final long FILE_LIMIT = 200L * 1024;

	private static final int MAX_FILES = 300;

	private final AttemptService attempts;

	private final ExamSessionService sessions;

	private final EnvironmentCatalog environments;

	private final ObjectStorage storage;

	private final GradingStore store;

	private final JdbcClient jdbc;

	ReviewService(AttemptService attempts, ExamSessionService sessions, EnvironmentCatalog environments, ObjectStorage storage, GradingStore store, JdbcClient jdbc) {
		this.attempts = attempts;
		this.sessions = sessions;
		this.environments = environments;
		this.storage = storage;
		this.store = store;
		this.jdbc = jdbc;
	}

	public Review review(UUID attemptId) {
		UUID sessionId = jdbc.sql("select session_id from attempts where id = :id").param("id", attemptId).query(UUID.class).optional()
			.orElseThrow(() -> notFound(attemptId));
		ResultRow row = attempts.results(sessionId).stream().filter(r -> attemptId.equals(r.attemptId())).findFirst().orElseThrow(() -> notFound(attemptId));
		ExamSnapshot exam = sessions.roster(sessionId).exam();
		Coding coding = exam.items().stream().map(ExamSnapshot.Item::content).filter(Coding.class::isInstance).map(Coding.class::cast).findFirst().orElse(null);
		UUID itemId = exam.items().stream().filter(item -> item.content() instanceof Coding).map(ExamSnapshot.Item::id).findFirst().orElse(null);
		GradingView grading = itemId == null ? null : store.latestForAttempt(attemptId, itemId).map(store::view).orElse(null);

		List<ReviewFile> files = List.of();
		boolean available = false;
		String key = jdbc.sql("select snapshot_key from workspaces where attempt_id = :id and status = 'FROZEN'").param("id", attemptId)
			.query(String.class).optional().orElse(null);
		if (coding != null && key != null) {
			var archive = storage.read(key, ARCHIVE_LIMIT);
			if (archive.isPresent()) {
				files = files(archive.get(), environments.starterFiles(coding.environmentId()));
				available = true;
			}
		}
		return new Review(attemptId, row.email(), row.name(), row.status(), row.submittedAt(), row.score(), row.maxScore(), grading, available, files);
	}

	/** The candidate's final text files, each against the starter project's version (changed files first). */
	static List<ReviewFile> files(byte[] gzippedTar, Map<String, String> starter) {
		Map<String, String> final_ = new TreeMap<>();
		try (TarArchiveInputStream tar = new TarArchiveInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(gzippedTar))))) {
			TarArchiveEntry entry;
			while ((entry = tar.getNextEntry()) != null) {
				if (!entry.isFile() || !entry.getName().startsWith("workspace/") || final_.size() >= MAX_FILES) {
					continue;
				}
				String path = entry.getName().substring("workspace/".length());
				if (skipped(path) || entry.getSize() > FILE_LIMIT) {
					continue;
				}
				String text = text(tar.readNBytes((int) entry.getSize()));
				if (text != null) {
					final_.put(path, text);
				}
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		List<ReviewFile> files = new ArrayList<>();
		final_.forEach((path, content) -> {
			String original = starter.get(path);
			files.add(new ReviewFile(path, original == null ? FileChange.ADDED : original.equals(content) ? FileChange.UNCHANGED : FileChange.MODIFIED, content, original));
		});
		starter.forEach((path, original) -> {
			if (!final_.containsKey(path) && !skipped(path)) {
				files.add(new ReviewFile(path, FileChange.DELETED, "", original));
			}
		});
		files.sort(Comparator.comparing((ReviewFile file) -> file.change() == FileChange.UNCHANGED).thenComparing(ReviewFile::path));
		return files;
	}

	private static boolean skipped(String path) {
		for (String segment : path.split("/")) {
			if (SKIPPED_FOLDERS.contains(segment)) {
				return true;
			}
		}
		return false;
	}

	/** The bytes as text, or null when they are not (a binary file). */
	private static String text(byte[] bytes) {
		try {
			return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(bytes)).toString().indexOf('\0') >= 0 ? null : new String(bytes, StandardCharsets.UTF_8);
		}
		catch (CharacterCodingException e) {
			return null;
		}
	}

	public Gradebook gradebook(UUID sessionId) {
		sessions.details(sessionId); // this institution's session, or not found
		List<ResultRow> results = attempts.results(sessionId);
		Map<UUID, GradingStore.Row> gradings = store.latestForAttempts(results.stream().map(ResultRow::attemptId).filter(java.util.Objects::nonNull).toList());
		List<GradebookRow> rows = new ArrayList<>();
		BigDecimal total = BigDecimal.ZERO;
		int graded = 0;
		int pending = 0;
		for (ResultRow row : results) {
			GradingStore.Row grading = row.attemptId() == null ? null : gradings.get(row.attemptId());
			boolean over = row.status() == CandidateStatus.SUBMITTED || row.status() == CandidateStatus.TERMINATED;
			BigDecimal score = over && !row.gradingPending() ? row.score() : null;
			BigDecimal choice = row.score() == null ? null : row.score().subtract(row.codingPoints() == null ? BigDecimal.ZERO : row.codingPoints());
			rows.add(new GradebookRow(row.attemptId(), row.email(), row.name(), row.status(), row.submittedAt(), row.autoSubmitted(), choice, row.codingPoints(),
					row.score(), row.maxScore(), grading == null ? null : grading.passed(), grading == null ? null : grading.total(),
					grading == null ? null : grading.status()));
			if (over && score != null) {
				total = total.add(score);
				graded++;
			}
			else if (over) {
				pending++;
			}
		}
		BigDecimal average = graded == 0 ? null : total.divide(BigDecimal.valueOf(graded), 2, RoundingMode.HALF_UP);
		boolean coding = sessions.roster(sessionId).exam().items().stream().anyMatch(item -> item.content() instanceof Coding);
		return new Gradebook(coding, rows, average, graded, pending);
	}

	private static NotFoundException notFound(UUID attemptId) {
		return new NotFoundException("Attempt not found", "No attempt with id " + attemptId + " in your institution.");
	}

}
