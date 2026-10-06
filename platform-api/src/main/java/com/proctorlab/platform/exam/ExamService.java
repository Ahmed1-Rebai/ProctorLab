package com.proctorlab.platform.exam;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.environment.EnvironmentCatalog;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.exam.ExamApi.ExamDetails;
import com.proctorlab.platform.exam.ExamApi.ExamRequest;
import com.proctorlab.platform.exam.ExamApi.ExamSummary;
import com.proctorlab.platform.exam.ExamApi.ItemRequest;
import com.proctorlab.platform.exam.ExamApi.ItemView;
import com.proctorlab.platform.identity.CurrentUser;

/** Exam authoring. All reads and writes are limited to the current user's institution by Hibernate. */
@Service
@Transactional
public class ExamService {

	private final ExamRepository exams;

	private final ExamSessionRepository sessions;

	private final Clock clock;

	private final EnvironmentCatalog environments;

	private final ExamImages images;

	private final JdbcClient jdbc;

	private final org.springframework.context.ApplicationEventPublisher events;

	ExamService(ExamRepository exams, ExamSessionRepository sessions, Clock clock, EnvironmentCatalog environments, ExamImages images,
			JdbcClient jdbc, org.springframework.context.ApplicationEventPublisher events) {
		this.events = events;
		this.exams = exams;
		this.sessions = sessions;
		this.clock = clock;
		this.environments = environments;
		this.images = images;
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public List<ExamSummary> list(boolean archived) {
		return exams.summaries(archived);
	}

	/** Puts an archived exam back in the list. */
	public ExamDetails restore(UUID id) {
		Exam exam = find(id);
		exam.restore(now());
		return ExamDetails.of(exam);
	}

	@Transactional(readOnly = true)
	public ExamDetails get(UUID id) {
		return ExamDetails.of(find(id));
	}

	public ExamDetails create(ExamRequest request) {
		Exam exam = new Exam(request.title(), request.description(), request.durationMinutes(),
				request.securityLevel(), CurrentUser.id(), now());
		if (request.checkIn() != null) {
			exam.setCheckIn(request.checkIn());
		}
		if (request.result() != null) {
			exam.setResult(request.result());
		}
		return ExamDetails.of(exams.save(exam));
	}

	public ExamDetails update(UUID id, ExamRequest request) {
		Exam exam = find(id);
		exam.update(request.title(), request.description(), request.durationMinutes(), request.securityLevel(), now());
		if (request.checkIn() != null) {
			exam.setCheckIn(request.checkIn());
		}
		if (request.result() != null && !request.result().equals(exam.getResult())) {
			exam.setResult(request.result());
			// Candidates who now pass get their certificate.
			events.publishEvent(new ExamResultChanged(exam.getId(), exam.getInstitutionId()));
		}
		return ExamDetails.of(exam);
	}

	/**
	 * Removes the exam from the teacher's list. Without candidates' results it is deleted, with its sessions (nobody started them)
	 * and its pictures. Once a candidate has started one of its sessions, their attempt, flags and grade depend on it: it is archived
	 * instead (hidden, everything kept), so removing never destroys a result.
	 */
	public ExamApi.Removal remove(UUID id) {
		Exam exam = find(id);
		boolean results = jdbc.sql("""
				select exists (select 1 from attempts a join exam_sessions s on s.id = a.session_id where s.exam_id = :exam)
				""").param("exam", id).query(Boolean.class).single();
		if (results) {
			exam.archive(now());
			return new ExamApi.Removal(ExamApi.RemovalOutcome.ARCHIVED);
		}
		sessions.deleteAll(sessions.findByExamIdOrderByStartsAtDesc(id));
		sessions.flush();
		images.deleteAll(id);
		exams.delete(exam);
		return new ExamApi.Removal(ExamApi.RemovalOutcome.DELETED);
	}

	public ItemView addItem(UUID examId, ItemRequest request) {
		Exam exam = find(examId);
		ItemContent content = checked(exam, null, request.content());
		ExamItem item = exam.addItem(request.points(), content, now());
		exams.flush();
		return ItemView.of(item);
	}

	public ItemView updateItem(UUID examId, UUID itemId, ItemRequest request) {
		Exam exam = find(examId);
		ExamItem item = findItem(exam, itemId);
		item.update(request.points(), checked(exam, item, request.content()), now());
		exam.touch(now());
		return ItemView.of(item);
	}

	public void deleteItem(UUID examId, UUID itemId) {
		Exam exam = find(examId);
		exam.removeItem(findItem(exam, itemId), now());
	}

	private Exam find(UUID id) {
		return exams.findById(id)
			.orElseThrow(() -> new NotFoundException("Exam not found", "No exam with id " + id + " in your institution."));
	}

	/**
	 * A coding task needs an environment of this institution that was built successfully, and an exam
	 * has one coding task: its candidates each get one workspace.
	 */
	private ItemContent checked(Exam exam, ExamItem editing, ItemContent content) {
		UUID imageId = switch (content) {
			case MultipleChoice mcq -> mcq.imageId();
			case Coding coding -> coding.imageId();
		};
		if (imageId != null && !images.belongsTo(imageId, exam.getId())) {
			throw ProblemException.badRequest("Unknown picture", "Upload the picture to this exam first.");
		}
		if (!(content instanceof Coding coding)) {
			return content;
		}
		if (exam.getItems().stream().anyMatch(other -> other != editing && other.getContent() instanceof Coding)) {
			throw ProblemException.conflict("One coding task per exam", "Each candidate gets one workspace, so an exam has one coding task.");
		}
		environments.latestBuilt(coding.environmentId()).orElseThrow(() -> ProblemException.conflict("Environment not ready",
				"Choose an environment that exists in your institution and has a successful build."));
		// The image is pinned when a session is scheduled, never taken from the request.
		return new Coding(coding.prompt(), coding.environmentId(), null, coding.hiddenTests(), coding.solution(), coding.imageId());
	}

	private static ExamItem findItem(Exam exam, UUID itemId) {
		return exam.item(itemId)
			.orElseThrow(() -> new NotFoundException("Question not found", "No question with id " + itemId + " in this exam."));
	}

	private Instant now() {
		return clock.instant();
	}

}
