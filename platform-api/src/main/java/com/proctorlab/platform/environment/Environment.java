package com.proctorlab.platform.environment;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

import com.proctorlab.contracts.Template;

@Entity
@Table(name = "environments")
class Environment {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "institution_id")
	private String institutionId;

	private String name;

	@Enumerated(EnumType.STRING)
	private Template template;

	/** The teacher's versions of the template's editable files, by name. */
	@JdbcTypeCode(SqlTypes.JSON)
	private Map<String, String> files = new HashMap<>();

	@Column(name = "created_by")
	private String createdBy;

	@Column(name = "created_at")
	private Instant createdAt;

	@Column(name = "updated_at")
	private Instant updatedAt;

	@Version
	private Long version;

	protected Environment() {
	}

	Environment(String name, Template template, Map<String, String> files, String createdBy, Instant now) {
		this.id = UUID.randomUUID();
		this.createdBy = createdBy;
		this.createdAt = now;
		update(name, template, files, now);
	}

	void update(String name, Template template, Map<String, String> files, Instant now) {
		this.name = name;
		this.template = template;
		this.files = new HashMap<>(files);
		this.updatedAt = now;
	}

	UUID getId() {
		return id;
	}

	String getInstitutionId() {
		return institutionId;
	}

	String getName() {
		return name;
	}

	Template getTemplate() {
		return template;
	}

	Map<String, String> getFiles() {
		return Map.copyOf(files);
	}

	Instant getUpdatedAt() {
		return updatedAt;
	}

}
