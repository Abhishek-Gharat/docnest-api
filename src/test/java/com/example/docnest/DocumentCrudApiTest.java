package com.example.docnest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DocumentCrudApiTest extends AbstractIntegrationTest {

	@Autowired
	ObjectMapper objectMapper;

	@Autowired
	JdbcTemplate jdbcTemplate;

	private String uploadText(String name, String content) throws Exception {
		MvcResult result = mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile(name, content))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asText();
	}

	@Test
	void listsDocumentsPaginatedAndSorted() throws Exception {
		String first = uploadText("a.txt", "First document");
		String second = uploadText("b.txt", "Second document");

		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(1))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.content[0].id").value(second))
				.andExpect(jsonPath("$.content[1].id").value(first));

		mockMvc.perform(get("/api/v1/documents").param("page", "0").param("size", "1")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.totalPages").value(2));
	}

	@Test
	void unknownSortFieldReturns400() throws Exception {
		mockMvc.perform(get("/api/v1/documents").param("sort", "size,desc")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_SORT"));
	}

	@Test
	void invalidPageSizeReturns400() throws Exception {
		mockMvc.perform(get("/api/v1/documents").param("size", "200")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isBadRequest());
	}

	@Test
	void detailReturnsFullMetadata() throws Exception {
		String id = uploadText("detail.txt", "Detail content");

		mockMvc.perform(get("/api/v1/documents/{id}", id).header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.title").value("detail"))
				.andExpect(jsonPath("$.filename").value("detail.txt"))
				.andExpect(jsonPath("$.mediaType").value("text/plain"))
				.andExpect(jsonPath("$.status").value("PROCESSING"))
				.andExpect(jsonPath("$.chunkCount").value(0))
				.andExpect(jsonPath("$.sizeBytes").isNumber());
	}

	@Test
	void foreignTenantCannotSeeOrTouchDocuments() throws Exception {
		String id = uploadText("secret.txt", "Tenant A secret");
		String otherTenant = java.util.UUID.randomUUID().toString();

		mockMvc.perform(get("/api/v1/documents/{id}", id).header(TENANT_HEADER, otherTenant))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/documents").header(TENANT_HEADER, otherTenant))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
		mockMvc.perform(delete("/api/v1/documents/{id}", id).header(TENANT_HEADER, otherTenant))
				.andExpect(status().isNotFound());

		mockMvc.perform(get("/api/v1/documents/{id}", id).header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk());
	}

	@Test
	void deleteRemovesDocumentAndChunks() throws Exception {
		String id = uploadText("delete-me.txt", "Will be deleted");

		mockMvc.perform(delete("/api/v1/documents/{id}", id).header(TENANT_HEADER, tenantId))
				.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/v1/documents/{id}", id).header(TENANT_HEADER, tenantId))
				.andExpect(status().isNotFound());

		Long chunks = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM document_chunks WHERE document_id = ?", Long.class,
				java.util.UUID.fromString(id));
		assertThat(chunks).isZero();
	}

	@Test
	void absentDocumentIs404() throws Exception {
		mockMvc.perform(get("/api/v1/documents/{id}", java.util.UUID.randomUUID())
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("DOCUMENT_NOT_FOUND"));
	}

	@Test
	void malformedDocumentIdIs404Not500() throws Exception {
		mockMvc.perform(get("/api/v1/documents/not-a-uuid").header(TENANT_HEADER, tenantId))
				.andExpect(status().isNotFound());
	}
}