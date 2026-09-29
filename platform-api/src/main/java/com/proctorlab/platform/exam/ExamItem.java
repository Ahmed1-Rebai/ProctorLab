package com.proctorlab.platform.exam;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** One question of an exam. Its content is stored as JSON (see {@link ItemContent}). */
@Entity
@Table(name = "exam_items")
public class ExamItem {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "exam_id")
	private Exam exam;

	private int position;

	private BigDecimal points;

	@JdbcTypeCode(SqlTypes.JSON)
	private ItemContent content;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "updated_at")
	private Instant updatedAt;

	protected ExamItem() {
	}

	ExamItem(Exam exam, int position, BigDecimal points, ItemContent content, Instant now) {
		this.id = UUID.randomUUID();
		this.exam = exam;
		this.position = position;
		this.points = points;
		this.content = content;
		this.createdAt = now;
		this.updatedAt = now;
	}

	void update(BigDecimal points, ItemContent content, Instant now) {
		this.points = points;
		this.content = content;
		this.updatedAt = now;
	}

	void moveTo(int position) {
		this.position = position;
	}

	public UUID getId() {
		return id;
	}

	public int getPosition() {
		return position;
	}

	public BigDecimal getPoints() {
		return points;
	}

	public ItemContent getContent() {
		return content;
	}

}
