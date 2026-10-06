package com.proctorlab.platform.identity;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MeController.class)
@Import({ SecurityConfig.class, BearerTokens.class, ClientTokens.class, MeControllerTest.TestClock.class })
class MeControllerTest {

	@TestConfiguration(proxyBeanMethods = false)
	static class TestClock {

		@Bean
		Clock clock() {
			return Clock.systemUTC();
		}

	}

	@Autowired
	MockMvc mvc;

	/** The organization's details (none here: the token's institution is not in the repository). */
	@MockitoBean
	com.proctorlab.platform.tenancy.InstitutionRepository institutions;

	@MockitoBean
	JwtDecoder jwtDecoder;

	@MockitoBean
	AccountProvisioning provisioning;

	@Test
	void returnsTheUserDescribedByTheToken() throws Exception {
		mvc.perform(get("/api/me").with(jwt().jwt(token -> token
				.subject("7f3c2a9e")
				.claim("preferred_username", "student1")
				.claim("name", "Demo Student")
				.claim("email", "student1@proctorlab.test")
				.claim("institutions", List.of("demo-university"))
				.claim("realm_access", Map.of("roles", List.of("student", "offline_access"))))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value("7f3c2a9e"))
			.andExpect(jsonPath("$.username").value("student1"))
			.andExpect(jsonPath("$.name").value("Demo Student"))
			.andExpect(jsonPath("$.institution").value("demo-university"))
			.andExpect(jsonPath("$.roles.length()").value(1))
			.andExpect(jsonPath("$.roles[0]").value("student"));
	}

	@Test
	void rejectsRequestsWithoutToken() throws Exception {
		mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
	}

}
