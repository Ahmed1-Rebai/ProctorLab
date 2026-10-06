package com.proctorlab.platform.tenancy;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A school or company using ProctorLab. Its id is the slug of the matching Keycloak group. */
@Entity
@Table(name = "institutions")
public class Institution {

	@Id
	private String id;

	private String name;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	/** UNIVERSITY, COMPANY, CERTIFICATION or TRAINER: the app's wording follows it (a teacher, a recruiter, an examiner…). */
	@Column(insertable = false, updatable = false)
	private String type;

	/** CONTRACT (billed outside the platform) or PAY_PER_SESSION (each session paid before it opens). */
	@Column(insertable = false, updatable = false)
	private String plan;

	@Column(name = "owner_id", insertable = false, updatable = false)
	private String ownerId;

	protected Institution() {
	}

	public String getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public String getType() {
		return type;
	}

	public String getPlan() {
		return plan;
	}

	public String getOwnerId() {
		return ownerId;
	}

}
