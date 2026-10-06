package com.proctorlab.platform.account;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.proctorlab.platform.ApiTestSupport;

/** A new account creates its organization, or joins the one that invited it; Keycloak itself is replaced by a mock. */
class OnboardingApiTests extends ApiTestSupport {

	@MockitoBean
	IdentityDirectory directory;

	private String subject;

	private String email;

	@BeforeEach
	void aNewAccount() {
		subject = "new-" + UUID.randomUUID();
		email = subject + "@acme.test";
		when(directory.ensureGroup(anyString())).thenAnswer(call -> "group-" + call.getArgument(0));
	}

	/** Just signed up: an email (verified or not), no organization, no role. */
	private RequestPostProcessor newAccount(boolean verified) {
		return jwt().jwt(token -> token.subject(subject).claim("preferred_username", email).claim("email", email)
			.claim("email_verified", verified).claim("name", "Sami Trabelsi"));
	}

	/** The same account after its token was refreshed: in the organization, with its roles. */
	private RequestPostProcessor joined(String organization, String... roles) {
		return jwt().jwt(token -> token.subject(subject).claim("preferred_username", email).claim("email", email)
			.claim("email_verified", true).claim("name", "Sami Trabelsi").claim("institutions", List.of(organization)))
			.authorities(java.util.Arrays.stream(roles).map(r -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r)).toList());
	}

	private ResultActions create(RequestPostProcessor account, String body) throws Exception {
		return mvc.perform(post("/api/onboarding/organization").with(account).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String organization(String name, String type) {
		return "{\"name\": \"%s\", \"type\": \"%s\", \"country\": \"TN\", \"billingEmail\": null}".formatted(name, type);
	}

	@Test
	void aNewAccountHasNoOrganizationYet() throws Exception {
		mvc.perform(get("/api/me").with(newAccount(true)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.institution").doesNotExist())
			.andExpect(jsonPath("$.organization").doesNotExist());
		mvc.perform(get("/api/onboarding").with(newAccount(true)))
			.andExpect(jsonPath("$.hasOrganization").value(false))
			.andExpect(jsonPath("$.emailVerified").value(true))
			.andExpect(jsonPath("$.invitations").isEmpty());
		// Everything else still needs an organization.
		mvc.perform(get("/api/exams").with(newAccount(true))).andExpect(status().isForbidden());
	}

	@Test
	void aHiringTeamCreatesItsOrganizationAndOwnsIt() throws Exception {
		String name = "Acme Recruiting " + subject.substring(4, 10);
		String slug = "acme-recruiting-" + subject.substring(4, 10);
		create(newAccount(true), organization(name, "COMPANY"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.organizationId").value(slug))
			.andExpect(jsonPath("$.type").value("COMPANY"))
			.andExpect(jsonPath("$.roles").value(contains("teacher", "admin")));
		verify(directory).ensureGroup(slug);
		verify(directory).addToGroup(subject, "group-" + slug);
		verify(directory).grantRealmRoles(subject, List.of("teacher", "admin"));

		// Once the token carries the organization: an owner on the pay-per-session plan.
		mvc.perform(get("/api/me").with(joined(slug, "teacher", "admin")))
			.andExpect(jsonPath("$.organization.name").value(name))
			.andExpect(jsonPath("$.organization.type").value("COMPANY"))
			.andExpect(jsonPath("$.organization.plan").value("PAY_PER_SESSION"))
			.andExpect(jsonPath("$.organization.owner").value(true));
		mvc.perform(post("/api/exams").with(joined(slug, "teacher", "admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\": \"Backend test\", \"durationMinutes\": 90, \"securityLevel\": \"BROWSER\"}"))
			.andExpect(status().isCreated());

		// One organization per account, even before the token was refreshed.
		create(newAccount(true), organization("Another", "COMPANY")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Already in an organization"));
	}

	@Test
	void namesAlreadyTakenGetANumber() throws Exception {
		String name = "Institut Supérieur " + subject.substring(4, 10);
		String slug = "institut-superieur-" + subject.substring(4, 10);
		when(directory.groupExists(slug)).thenReturn(true); // already a group in Keycloak (created by an administrator)
		create(newAccount(true), organization(name, "UNIVERSITY")).andExpect(jsonPath("$.organizationId").value(slug + "-2"));
		subject = "new-" + UUID.randomUUID();
		email = subject + "@acme.test";
		create(newAccount(true), organization(name, "CERTIFICATION")).andExpect(jsonPath("$.organizationId").value(slug + "-3"));
	}

	@Test
	void theEmailMustBeVerifiedAndTheRequestValid() throws Exception {
		create(newAccount(false), organization("Acme", "COMPANY")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.title").value("Email not verified"));
		create(newAccount(true), "{\"name\": \"A\", \"type\": \"SPACESHIP\", \"country\": \"TN\"}").andExpect(status().isBadRequest());
		create(newAccount(true), "{\"name\": \"Acme\", \"type\": \"COMPANY\", \"country\": \"Tunisia\"}").andExpect(status().isBadRequest());
		verify(directory, never()).grantRealmRoles(anyString(), org.mockito.ArgumentMatchers.anyList());
	}

	@Test
	void anInvitedCandidateJoinsTheOrganizationThatInvitedThem() throws Exception {
		String school = institution();
		Person teacher = person(school, "teacher");
		String examId = createExam(teacher, 30);
		addQuestion(teacher, examId, 1, "a");
		Instant now = clock.instant();
		String sessionId = scheduleSession(teacher, examId, now.plus(Duration.ofHours(1)), now.plus(Duration.ofHours(3)));
		invite(teacher, sessionId, email);

		mvc.perform(get("/api/onboarding").with(newAccount(true)))
			.andExpect(jsonPath("$.invitations[0].organizationId").value(school))
			.andExpect(jsonPath("$.invitations[0].type").value("UNIVERSITY"))
			.andExpect(jsonPath("$.invitations[0].sessions.length()").value(1));
		// Not before the email is verified: anyone can type an address.
		mvc.perform(get("/api/onboarding").with(newAccount(false))).andExpect(jsonPath("$.invitations").isEmpty());
		join(newAccount(false), school).andExpect(status().isForbidden());
		join(newAccount(true), institution()).andExpect(status().isForbidden()).andExpect(jsonPath("$.title").value("Not invited"));

		join(newAccount(true), school).andExpect(status().isOk()).andExpect(jsonPath("$.roles").value(contains("student")));
		verify(directory).grantRealmRoles(subject, List.of("student"));
		mvc.perform(get("/api/my/sessions").with(joined(school, "student")))
			.andExpect(jsonPath("$[0].sessionId").value(sessionId));
	}

	private ResultActions join(RequestPostProcessor account, String organization) throws Exception {
		return mvc.perform(post("/api/onboarding/candidate").with(account).contentType(MediaType.APPLICATION_JSON)
			.content("{\"organizationId\": \"%s\"}".formatted(organization)));
	}

}
