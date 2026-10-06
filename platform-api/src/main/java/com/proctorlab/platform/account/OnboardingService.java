package com.proctorlab.platform.account;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proctorlab.platform.account.AccountApi.Invitation;
import com.proctorlab.platform.account.AccountApi.Joined;
import com.proctorlab.platform.account.AccountApi.OnboardingState;
import com.proctorlab.platform.account.AccountApi.OrganizationRequest;
import com.proctorlab.platform.audit.AuditLog;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.identity.CurrentUser;
import com.proctorlab.platform.tenancy.CurrentTenant;

/**
 * A new account's first step: create its organization, or join, as a candidate, an organization that invited its email.
 * The database rows are written first, then Keycloak is told (a group, the user in it, the roles): if Keycloak refuses,
 * the transaction is undone. The app then refreshes its token, which carries the organization and the roles.
 */
@Service
@Transactional
public class OnboardingService {

	/** The owner creates exams (teacher) and manages the organization and its payments (admin). */
	static final List<String> OWNER_ROLES = List.of("teacher", "admin");

	static final List<String> CANDIDATE_ROLES = List.of("student");

	private final JdbcClient jdbc;

	private final IdentityDirectory directory;

	private final AuditLog audit;

	OnboardingService(JdbcClient jdbc, IdentityDirectory directory, AuditLog audit) {
		this.jdbc = jdbc;
		this.directory = directory;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public OnboardingState state() {
		boolean has = CurrentTenant.fromSecurityContext().isPresent();
		String email = CurrentUser.email();
		boolean verified = emailVerified();
		return new OnboardingState(has, email.isBlank() ? null : email, verified, has || !verified || email.isBlank() ? List.of() : invitations(email));
	}

	/** The organizations whose sessions invited this email, with those sessions' titles. */
	private List<Invitation> invitations(String email) {
		record Row(String id, String name, String type, String session) {
		}
		List<Row> rows = jdbc.sql("""
				select i.id, i.name, i.type, s.title
				from session_candidates sc
				join exam_sessions s on s.id = sc.session_id
				join institutions i on i.id = sc.institution_id
				where sc.email = lower(:email)
				order by i.name, s.starts_at
				""")
			.param("email", email)
			.query((rs, n) -> new Row(rs.getString("id"), rs.getString("name"), rs.getString("type"), rs.getString("title")))
			.list();
		Map<String, Invitation> byOrganization = new LinkedHashMap<>();
		for (Row row : rows) {
			Invitation current = byOrganization.get(row.id());
			List<String> sessions = new java.util.ArrayList<>(current == null ? List.of() : current.sessions());
			sessions.add(row.session());
			byOrganization.put(row.id(), new Invitation(row.id(), row.name(), OrganizationType.valueOf(row.type()), List.copyOf(sessions)));
		}
		return List.copyOf(byOrganization.values());
	}

	/** Creates the account's organization, the account becoming its owner; each new organization pays per session. */
	public Joined createOrganization(OrganizationRequest request) {
		requireNoOrganization();
		if (!emailVerified()) {
			throw ProblemException.forbidden("Email not verified", "Confirm your email address first, with the link we sent you.");
		}
		String name = request.name().strip();
		String slug = uniqueSlug(name);
		jdbc.sql("""
				insert into institutions (id, name, type, country, billing_email, owner_id, plan)
				values (:id, :name, :type, :country, :billing, :owner, 'PAY_PER_SESSION')
				""")
			.param("id", slug).param("name", name).param("type", request.type().name()).param("country", request.country())
			.param("billing", request.billingEmail() == null || request.billingEmail().isBlank() ? CurrentUser.email() : request.billingEmail().strip())
			.param("owner", CurrentUser.id())
			.update();
		recordUser(slug);
		audit.record(slug, "ORGANIZATION_CREATED", "ORGANIZATION", targetId(slug), Map.of("name", name, "type", request.type().name()));
		String group = directory.ensureGroup(slug);
		directory.addToGroup(CurrentUser.id(), group);
		directory.grantRealmRoles(CurrentUser.id(), OWNER_ROLES);
		return new Joined(slug, name, request.type(), OWNER_ROLES);
	}

	/** Joins, as a candidate, an organization that invited this account's verified email to one of its sessions. */
	public Joined joinAsCandidate(String organizationId) {
		requireNoOrganization();
		String email = CurrentUser.email();
		if (!emailVerified() || email.isBlank()) {
			throw ProblemException.forbidden("Email not verified", "Confirm your email address first, with the link we sent you.");
		}
		Invitation invitation = invitations(email).stream().filter(i -> i.organizationId().equals(organizationId)).findFirst()
			.orElseThrow(() -> ProblemException.forbidden("Not invited", "This organization has not invited " + email + " to an exam."));
		recordUser(organizationId);
		audit.record(organizationId, "CANDIDATE_JOINED", "ORGANIZATION", targetId(organizationId), Map.of("email", email));
		String group = directory.ensureGroup(organizationId);
		directory.addToGroup(CurrentUser.id(), group);
		directory.grantRealmRoles(CurrentUser.id(), CANDIDATE_ROLES);
		return new Joined(organizationId, invitation.organizationName(), invitation.type(), CANDIDATE_ROLES);
	}

	private void requireNoOrganization() {
		boolean known = jdbc.sql("select exists (select 1 from users where id = :id)").param("id", CurrentUser.id()).query(Boolean.class).single();
		if (CurrentTenant.fromSecurityContext().isPresent() || known) {
			throw ProblemException.conflict("Already in an organization",
					"Your account already belongs to an organization. Sign out and in again if you do not see it yet.");
		}
	}

	private void recordUser(String institution) {
		jdbc.sql("""
				insert into users (id, institution_id, username, display_name, email) values (:id, :institution, :username, :name, :email)
				""")
			.param("id", CurrentUser.id()).param("institution", institution)
			.param("username", CurrentUser.username()).param("name", CurrentUser.displayName()).param("email", CurrentUser.email())
			.update();
	}

	/** "Acme Recruiting" becomes acme-recruiting (acme-recruiting-2 if taken, here or in Keycloak). */
	String uniqueSlug(String name) {
		String base = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		if (base.length() > 48) {
			base = base.substring(0, 48).replaceAll("-+$", "");
		}
		if (base.length() < 2) {
			base = "organization";
		}
		String slug = base;
		for (int n = 2; taken(slug); n++) {
			slug = base + "-" + n;
		}
		return slug;
	}

	private boolean taken(String slug) {
		return jdbc.sql("select exists (select 1 from institutions where id = :id)").param("id", slug).query(Boolean.class).single()
				|| directory.groupExists(slug);
	}

	/** The audit log's target of an organization (its ids are names, the column a UUID). */
	private static UUID targetId(String organization) {
		return UUID.nameUUIDFromBytes(("organization:" + organization).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private static boolean emailVerified() {
		return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
				&& Boolean.TRUE.equals(token.getToken().getClaimAsBoolean("email_verified"));
	}

}
