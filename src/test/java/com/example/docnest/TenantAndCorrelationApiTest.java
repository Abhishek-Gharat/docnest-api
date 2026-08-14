package com.example.docnest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantAndCorrelationApiTest extends AbstractIntegrationTest {

	@Autowired
	ObjectMapper objectMapper;

	@Test
	void missingTenantHeaderReturns400ProblemDetails() throws Exception {
		mockMvc.perform(get("/api/v1/documents"))
				.andExpect(status().isBadRequest())
				.andExpect(result -> {
					String body = result.getResponse().getContentAsString();
					JsonNode json = objectMapper.readTree(body);
					assertThat(json.path("code").asText()).isEqualTo("INVALID_TENANT");
					assertThat(json.path("title").asText()).isEqualTo("Invalid tenant");
					assertThat(json.path("status").asInt()).isEqualTo(400);
				});
	}

	@Test
	void malformedTenantHeaderReturns400() throws Exception {
		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, "not-a-uuid"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_TENANT"));
	}

	@Test
	void actuatorDoesNotRequireTenant() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk());
	}

	@Test
	void correlationIdIsGeneratedAndEchoed() throws Exception {
		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andExpect(result -> {
					String correlation = result.getResponse().getHeader("X-Correlation-Id");
					assertThat(correlation).isNotBlank();
					assertThat(UUID.fromString(correlation)).isNotNull();
				});
	}

	@Test
	void providedCorrelationIdIsEchoed() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, tenantId)
						.header("X-Correlation-Id", correlation))
				.andExpect(status().isOk())
				.andExpect(result ->
						assertThat(result.getResponse().getHeader("X-Correlation-Id")).isEqualTo(correlation));
	}

	@Test
	void problemDetailsIncludeCorrelationId() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, "bad-tenant")
						.header("X-Correlation-Id", correlation))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.correlationId").value(correlation));
	}

	@Test
	void uploadResponseIsAcceptedJson() throws Exception {
		MvcResult result = mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("hello.txt", "Hello world content."))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.status").value("PROCESSING"))
				.andExpect(jsonPath("$.duplicate").value(false))
				.andExpect(jsonPath("$.statusUrl").value(org.hamcrest.Matchers.startsWith("/api/v1/documents/")))
				.andReturn();

		assertThat(result.getResponse().getContentType()).contains("application/json");
	}
}