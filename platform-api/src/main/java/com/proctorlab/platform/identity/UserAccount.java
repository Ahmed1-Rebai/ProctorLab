package com.proctorlab.platform.identity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.TenantId;

/** A person known to ProctorLab, created automatically on their first request. */
@Entity
@Table(name = "users")
public class UserAccount {

	@Id
	private String id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	private String username;

	@Column(name = "display_name")
	private String displayName;

	private String email;

	@Column(name = "created_at", insertable = false, updatable = false)
	private Instant createdAt;

	protected UserAccount() {
	}

	public String getId() {
		return id;
	}

	public String getInstitutionId() {
		return institutionId;
	}

	public String getUsername() {
		return username;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getEmail() {
		return email;
	}

}
