package com.proctorlab.platform.attempt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.jspecify.annotations.Nullable;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** One candidate's sitting of a session. The deadline comes from the server clock only. */
@Entity
@Table(name = "attempts")
public class Attempt {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	@Column(name = "session_id")
	private UUID sessionId;

	@Column(name = "candidate_id")
	private String candidateId;

	@Enumerated(EnumType.STRING)
	private AttemptStatus status;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "started_at")
	private Instant startedAt;

	private Instant deadline;

	@Column(name = "submitted_at")
	private Instant submittedAt;

	@Column(name = "auto_submitted")
	private boolean autoSubmitted;

	private BigDecimal score;

	@Column(name = "max_score")
	private BigDecimal maxScore;

	/** Points of the coding task once graded (part of the score); null until then. */
	@Column(name = "coding_points")
	private BigDecimal codingPoints;

	@Enumerated(EnumType.STRING)
	private ClientKind client;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "device_info")
	private DeviceReport deviceInfo;

	@Column(name = "ended_by")
	private String endedBy;

	@Version
	private Long version;

	@ElementCollection
	@CollectionTable(name = "answers", joinColumns = @JoinColumn(name = "attempt_id"))
	@MapKeyColumn(name = "item_id")
	private Map<UUID, Answer> answers = new HashMap<>();

	protected Attempt() {
	}

	Attempt(UUID sessionId, String candidateId, Instant createdAt, @Nullable Instant startedAt, @Nullable Instant deadline,
			BigDecimal maxScore, ClientKind client, @Nullable DeviceReport deviceInfo) {
		this.id = UUID.randomUUID();
		this.createdAt = createdAt;
		this.client = client;
		this.deviceInfo = deviceInfo;
		this.sessionId = sessionId;
		this.candidateId = candidateId;
		this.status = AttemptStatus.IN_PROGRESS;
		this.startedAt = startedAt;
		this.deadline = deadline;
		this.maxScore = maxScore;
	}

	/** A Secure Client attempt: the check-in comes first, and the exam time starts once it is approved. */
	static Attempt checkingIn(UUID sessionId, String candidateId, Instant now, BigDecimal maxScore, DeviceReport deviceInfo) {
		Attempt attempt = new Attempt(sessionId, candidateId, now, null, null, maxScore, ClientKind.SECURE_CLIENT, deviceInfo);
		attempt.status = AttemptStatus.CHECKING_IN;
		return attempt;
	}

	/** The check-in was approved: the exam time starts now. */
	void begin(Instant now, Instant deadline) {
		this.status = AttemptStatus.IN_PROGRESS;
		this.startedAt = now;
		this.deadline = deadline;
	}

	/** A proctor ended the attempt: graded like a submission, but marked as ended. */
	void terminate(Map<UUID, BigDecimal> pointsByItem, Instant at, String proctorId) {
		submit(pointsByItem, at, false);
		this.status = AttemptStatus.TERMINATED;
		this.endedBy = proctorId;
	}

	/** Still running but past its deadline: it must be submitted with the answers saved so far. */
	boolean isExpired(Instant now) {
		return status == AttemptStatus.IN_PROGRESS && deadline != null && !now.isBefore(deadline);
	}

	void answer(UUID itemId, List<String> selected, Instant now) {
		answers.put(itemId, new Answer(institutionId, selected, now));
	}

	void submit(Map<UUID, BigDecimal> pointsByItem, Instant at, boolean automatic) {
		answers.forEach((itemId, answer) -> answer.pointsAwarded = pointsByItem.getOrDefault(itemId, BigDecimal.ZERO));
		// The coding task is graded after the exam, by the grading module: keep what it already awarded.
		this.score = pointsByItem.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
			.add(codingPoints == null ? BigDecimal.ZERO : codingPoints);
		this.status = AttemptStatus.SUBMITTED;
		this.submittedAt = at;
		this.autoSubmitted = automatic;
	}

	public UUID getId() {
		return id;
	}

	public UUID getSessionId() {
		return sessionId;
	}

	public String getInstitutionId() {
		return institutionId;
	}

	public String getCandidateId() {
		return candidateId;
	}

	public AttemptStatus getStatus() {
		return status;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getDeadline() {
		return deadline;
	}

	public Instant getSubmittedAt() {
		return submittedAt;
	}

	public boolean isAutoSubmitted() {
		return autoSubmitted;
	}

	public BigDecimal getScore() {
		return score;
	}

	public BigDecimal getCodingPoints() {
		return codingPoints;
	}

	public BigDecimal getMaxScore() {
		return maxScore;
	}

	public ClientKind getClient() {
		return client;
	}

	/** Selected option ids per question. */
	public Map<UUID, List<String>> getAnswers() {
		Map<UUID, List<String>> selected = new HashMap<>();
		answers.forEach((itemId, answer) -> selected.put(itemId, List.copyOf(answer.selected)));
		return selected;
	}

	@Embeddable
	public static class Answer {

		@Column(name = "institution_id")
		private String institutionId;

		@JdbcTypeCode(SqlTypes.JSON)
		private List<String> selected;

		@Column(name = "points_awarded")
		private BigDecimal pointsAwarded;

		@Column(name = "updated_at")
		private Instant updatedAt;

		protected Answer() {
		}

		Answer(String institutionId, List<String> selected, Instant updatedAt) {
			this.institutionId = institutionId;
			this.selected = List.copyOf(selected);
			this.updatedAt = updatedAt;
		}

	}

}
