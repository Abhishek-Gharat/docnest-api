package com.example.docnest;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OversizeUploadApiTest extends AbstractIntegrationTest {

	@DynamicPropertySource
	static void smallUploadLimit(DynamicPropertyRegistry registry) {
		registry.add("app.upload.max-size-bytes", () -> "2048");
	}

	@Test
	void oversizeUploadReturns413() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("big.txt", "x".repeat(3000)))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isPayloadTooLarge())
				.andExpect(jsonPath("$.code").value("DOCUMENT_TOO_LARGE"));
	}
}