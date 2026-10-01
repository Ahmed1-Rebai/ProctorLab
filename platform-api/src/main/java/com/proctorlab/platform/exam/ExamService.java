package com.proctorlab.platform.exam;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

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

	ExamService(ExamRepository exams, ExamSessionRepository sessions, Clock clock, EnvironmentCatalog environments) {
		this.exams = exams;
		this.sessions = sessions;
		this.clock = clock;
		this.environments = environments;
	}

	@Transactional(readOnly = true)
	public List<ExamSummary> list() {
		return exams.summaries();
	}

	@Transactional(readOnly = true)
	public ExamDetails get(UUID id) {
		return ExamDetails.of(find(id));
	}

	public ExamDetails create(ExamRequest request) {
		Exam exam = new Exam(request.title(), request.description(), request.durationMinutes(),
				request.securityLevel(), CurrentUser.id(), now());
		return ExamDetails.of(exams.save(exam));
	}

	public ExamDetails update(UUID id, ExamRequest request) {
		Exam exam = find(id);
		exam.update(request.title(), request.description(), request.durationMinutes(), request.securityLevel(), now());
		return ExamDetails.of(exam);
	}

	public void delete(UUID id) {
		Exam exam = find(id);
		if (sessions.existsByExamId(id)) {
			throw ProblemException.conflict("Exam has sessions",
					"Delete this exam's sessions first. Each session keeps its own copy of the questions.");
		}
		exams.delete(exam);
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
		if (!(content instanceof Coding coding)) {
			return content;
		}
		if (exam.getItems().stream().anyMatch(other -> other != editing && other.getContent() instanceof Coding)) {
			throw ProblemException.conflict("One coding task per exam", "Each candidate gets one workspace, so an exam has one coding task.");
		}
		environments.latestBuilt(coding.environmentId()).orElseThrow(() -> ProblemException.conflict("Environment not ready",
				"Choose an environment that exists in your institution and has a successful build."));
		// The image is pinned when a session is scheduled, never taken from the request.
		return new Coding(coding.prompt(), coding.environmentId(), null, coding.hiddenTests(), coding.solution());
	}

	private static ExamItem findItem(Exam exam, UUID itemId) {
		return exam.item(itemId)
			.orElseThrow(() -> new NotFoundException("Question not found", "No question with id " + itemId + " in this exam."));
	}

	private Instant now() {
		return clock.instant();
	}

}
