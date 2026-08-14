package com.example.docnest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthEndpointTest extends AbstractIntegrationTest {

	@Autowired
	MockMvc mockMvc;

	@Test
	void healthReportsDatabaseAndModelProviderComponents() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components.db.status").value("UP"))
				.andExpect(jsonPath("$.components.modelProvider.status").value("UP"))
				.andExpect(jsonPath("$.components.modelProvider.details.embeddingProvider").value("deterministic"))
				.andExpect(jsonPath("$.components.modelProvider.details.chatProvider").value("deterministic"));
	}
}