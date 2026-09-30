package com.proctorlab.platform;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

/** The OpenAPI description, from which the TypeScript clients are generated. */
class ApiDescriptionTests extends ApiTestSupport {

	@Test
	void primitiveFieldsAreRequired() throws Exception {
		mvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.components.schemas.ExamRequest.required", hasItem("durationMinutes")))
			.andExpect(jsonPath("$.components.schemas.MultipleChoice.required", hasItem("multipleAnswers")))
			.andExpect(jsonPath("$.components.schemas.Option.required", hasItem("correct")))
			.andExpect(jsonPath("$.components.schemas.DeviceReport.required", hasItems("displays", "virtualMachine")));
	}

	@Test
	void eachRequestBodyHasItsOwnSchema() throws Exception {
		mvc.perform(get("/v3/api-docs"))
			.andExpect(jsonPath("$.paths['/api/sessions/{sessionId}/attempts'].post.requestBody.content['application/json'].schema['$ref']")
				.value("#/components/schemas/StartRequest"))
			.andExpect(jsonPath("$.paths['/api/client/attempts'].post.requestBody.content['application/json'].schema['$ref']")
				.value("#/components/schemas/ClientStartRequest"))
			.andExpect(jsonPath("$.components.schemas.ClientStartRequest.required", hasItems("accessCode", "systemCheck")));
	}

}
