package com.proctorlab.platform.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;
import com.proctorlab.platform.tenancy.MissingInstitutionException;

/** Records what the signed-in staff member did, in their institution. Entries are never changed. */
@Service
public class AuditLog {

	public record Entry(String actorId, String action, String targetType, UUID targetId, Map<String, Object> details, Instant at) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	AuditLog(JdbcClient jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	/**
	 * In a named institution: for what happens before the actor's token carries one (an account creating its organization).
	 */
	public void record(String institution, String action, String targetType, UUID targetId, Map<String, ?> details) {
		jdbc.sql("""
				insert into audit_log (id, institution_id, actor_id, action, target_type, target_id, details, at)
				values (:id, :institution, :actor, :action, :type, :target, cast(:details as jsonb), :at)
				""")
			.param("id", UUID.randomUUID())
			.param("institution", institution)
			.param("actor", CurrentUser.id())
			.param("action", action)
			.param("type", targetType)
			.param("target", targetId)
			.param("details", json.writeValueAsString(details))
			.param("at", Timestamp.from(clock.instant()))
			.update();
	}

	/** E.g. record("EVENT_DISMISSED", "EVENT", eventId, Map.of("note", "…")). */
	public void record(String action, String targetType, UUID targetId, Map<String, ?> details) {
		jdbc.sql("""
				insert into audit_log (id, institution_id, actor_id, action, target_type, target_id, details, at)
				values (:id, :institution, :actor, :action, :type, :target, cast(:details as jsonb), :at)
				""")
			.param("id", UUID.randomUUID())
			.param("institution", CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new))
			.param("actor", CurrentUser.id())
			.param("action", action)
			.param("type", targetType)
			.param("target", targetId)
			.param("details", json.writeValueAsString(details))
			.param("at", Timestamp.from(clock.instant()))
			.update();
	}

	/** What was done about one attempt, check-in or event, oldest first. */
	public List<Entry> forTarget(UUID targetId) {
		return jdbc.sql("""
				select actor_id, action, target_type, target_id, details::text as details, at from audit_log
				where target_id = :target and institution_id = :institution order by at
				""")
			.param("target", targetId)
			.param("institution", CurrentTenant.fromSecurityContext().orElseThrow(MissingInstitutionException::new))
			.query((rs, n) -> new Entry(rs.getString("actor_id"), rs.getString("action"), rs.getString("target_type"),
					rs.getObject("target_id", UUID.class), json.readValue(rs.getString("details"), new TypeReference<Map<String, Object>>() {
					}), rs.getTimestamp("at").toInstant()))
			.list();
	}

}
