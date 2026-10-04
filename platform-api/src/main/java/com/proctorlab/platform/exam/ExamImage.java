package com.proctorlab.platform.exam;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.TenantId;

/** A picture of a question; the bytes are in the object storage. */
@Entity
@Table(name = "exam_images")
class ExamImage {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	@Column(name = "exam_id")
	private UUID examId;

	@Column(name = "object_key")
	private String objectKey;

	@Column(name = "content_type")
	private String contentType;

	@Column(name = "size_bytes")
	private long size;

	@Column(name = "created_at")
	private Instant createdAt;

	protected ExamImage() {
	}

	ExamImage(UUID id, UUID examId, String objectKey, String contentType, long size, Instant now) {
		this.id = id;
		this.examId = examId;
		this.objectKey = objectKey;
		this.contentType = contentType;
		this.size = size;
		this.createdAt = now;
	}

	UUID getId() {
		return id;
	}

	UUID getExamId() {
		return examId;
	}

	String getObjectKey() {
		return objectKey;
	}

	String getContentType() {
		return contentType;
	}

	long getSize() {
		return size;
	}

}
