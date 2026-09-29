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

}
