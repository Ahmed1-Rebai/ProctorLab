package com.proctorlab.platform.exam;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A scheduled sitting of an exam: a time window, an access code and the invited candidates. */
@Entity
@Table(name = "exam_sessions")
public class ExamSession {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	@Column(name = "exam_id")
	private UUID examId;

	private String title;

	@Column(name = "starts_at")
	private Instant startsAt;

	@Column(name = "ends_at")
	private Instant endsAt;

	@Column(name = "access_code")
	private String accessCode;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "exam_snapshot")
	private ExamSnapshot exam;

	@Column(name = "created_by")
	private String createdBy;

	@Column(name = "created_at")
	private Instant createdAt;

	@ElementCollection
	@CollectionTable(name = "session_candidates", joinColumns = @JoinColumn(name = "session_id"))
	private Set<Candidate> candidates = new HashSet<>();

	protected ExamSession() {
	}

	ExamSession(UUID examId, String title, Instant startsAt, Instant endsAt, String accessCode, ExamSnapshot exam,
			String createdBy, Instant now) {
		this.id = UUID.randomUUID();
		this.examId = examId;
		this.title = title;
		this.startsAt = startsAt;
		this.endsAt = endsAt;
		this.accessCode = accessCode;
		this.exam = exam;
		this.createdBy = createdBy;
		this.createdAt = now;
	}

	/** Replaces the exam this session keeps (a teacher refreshed its hidden tests). */
	void replaceExam(ExamSnapshot exam) {
		this.exam = exam;
	}

	/** Adds the candidate unless already invited; returns whether it was added. */
	boolean invite(String email, Instant now) {
		return candidates.add(new Candidate(email, institutionId, now));
	}

	boolean uninvite(String email) {
		return candidates.removeIf(candidate -> candidate.email.equals(email));
	}

	boolean isInvited(String email) {
		return candidates.stream().anyMatch(candidate -> candidate.email.equals(email));
	}

	SessionStatus status(Instant now) {
		return SessionStatus.at(now, startsAt, endsAt);
	}

	public UUID getId() {
		return id;
	}

	public UUID getExamId() {
		return examId;
	}

	public String getTitle() {
		return title;
	}

	public Instant getStartsAt() {
		return startsAt;
	}

	public Instant getEndsAt() {
		return endsAt;
	}

	public String getAccessCode() {
		return accessCode;
	}

	public ExamSnapshot getExam() {
		return exam;
	}

	/** Invited candidates, earliest invitation first. */
	public List<Candidate> getCandidates() {
		return candidates.stream()
			.sorted(Comparator.comparing(Candidate::getInvitedAt).thenComparing(Candidate::getEmail))
			.toList();
	}

	@Embeddable
	public static class Candidate {

		private String email;

		@Column(name = "institution_id")
		private String institutionId;

		@Column(name = "invited_at")
		private Instant invitedAt;

		protected Candidate() {
		}

		Candidate(String email, String institutionId, Instant invitedAt) {
			this.email = email;
			this.institutionId = institutionId;
			this.invitedAt = invitedAt;
		}

		public String getEmail() {
			return email;
		}

		public Instant getInvitedAt() {
			return invitedAt;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Candidate candidate && candidate.email.equals(email);
		}

		@Override
		public int hashCode() {
			return Objects.hash(email);
		}

	}

}
