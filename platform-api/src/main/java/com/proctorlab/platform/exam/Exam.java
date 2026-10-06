package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "exams")
public class Exam {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	private String title;

	private String description;

	@Column(name = "duration_minutes")
	private int durationMinutes;

	@Enumerated(EnumType.STRING)
	@Column(name = "security_level")
	private SecurityLevel securityLevel;

	@Column(name = "created_by")
	private String createdBy;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "updated_at")
	private Instant updatedAt;

	/** When the exam was removed while candidates' results depended on it: it leaves the list, the results stay. */
	@Column(name = "archived_at")
	private Instant archivedAt;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "proctoring_config")
	private ProctoringConfig proctoringConfig = new ProctoringConfig(null, null);

	@Version
	private Long version;

	@OneToMany(mappedBy = "exam", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<ExamItem> items = new ArrayList<>();

	protected Exam() {
	}

	Exam(String title, String description, int durationMinutes, SecurityLevel securityLevel, String createdBy,
			Instant now) {
		this.id = UUID.randomUUID();
		this.createdBy = createdBy;
		this.createdAt = now;
		update(title, description, durationMinutes, securityLevel, now);
	}

	void setCheckIn(CheckInPolicy policy) {
		this.proctoringConfig = new ProctoringConfig(policy, proctoringConfig == null ? null : proctoringConfig.result());
	}

	void setResult(ResultPolicy policy) {
		this.proctoringConfig = new ProctoringConfig(proctoringConfig == null ? null : proctoringConfig.checkIn(), policy);
	}

	/** The pass mark and whether passing candidates get a certificate (none, unless the teacher set them). */
	public ResultPolicy getResult() {
		return proctoringConfig == null ? ResultPolicy.NONE : proctoringConfig.resultOrNone();
	}

	/** How the exam's check-in ends (a proctor approves and the room is scanned, unless the teacher chose otherwise). */
	public CheckInPolicy getCheckIn() {
		return proctoringConfig == null ? CheckInPolicy.DEFAULT : proctoringConfig.checkInOrDefault();
	}

	void update(String title, String description, int durationMinutes, SecurityLevel securityLevel, Instant now) {
		this.title = title;
		this.description = description;
		this.durationMinutes = durationMinutes;
		this.securityLevel = securityLevel;
		this.updatedAt = now;
	}

	ExamItem addItem(BigDecimal points, ItemContent content, Instant now) {
		ExamItem item = new ExamItem(this, items.size(), points, content, now);
		items.add(item);
		updatedAt = now;
		return item;
	}

	void removeItem(ExamItem item, Instant now) {
		items.remove(item);
		for (int position = 0; position < items.size(); position++) {
			items.get(position).moveTo(position);
		}
		updatedAt = now;
	}

	Optional<ExamItem> item(UUID itemId) {
		return items.stream().filter(item -> item.getId().equals(itemId)).findFirst();
	}

	BigDecimal totalPoints() {
		return items.stream().map(ExamItem::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	void archive(Instant now) {
		archivedAt = now;
		updatedAt = now;
	}

	void restore(Instant now) {
		archivedAt = null;
		updatedAt = now;
	}

	public boolean isArchived() {
		return archivedAt != null;
	}

	void touch(Instant now) {
		updatedAt = now;
	}

	public String getInstitutionId() {
		return institutionId;
	}

	public UUID getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public int getDurationMinutes() {
		return durationMinutes;
	}

	public SecurityLevel getSecurityLevel() {
		return securityLevel;
	}

	public String getCreatedBy() {
		return createdBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public List<ExamItem> getItems() {
		return List.copyOf(items);
	}

}
