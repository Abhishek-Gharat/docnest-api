package com.example.docnest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UploadApiTest extends AbstractIntegrationTest {

	@Autowired
	ObjectMapper objectMapper;

	@Test
	void uploadsSupportedTypesWith202() throws Exception {
		assertThat(upload(TestFiles.textFile("notes.txt", "Some notes here.")).path("status").asText())
				.isEqualTo("PROCESSING");
		assertThat(upload(TestFiles.markdownFile("policy.md", "# Policy\n\nRules here."))
				.path("status").asText()).isEqualTo("PROCESSING");
		assertThat(upload(TestFiles.pdfFile("fees.pdf", "Fee policy page one."))
				.path("status").asText()).isEqualTo("PROCESSING");
		assertThat(upload(TestFiles.docxFile("report.docx",
				"<w:body><w:p><w:r><w:t>Report body.</w:t></w:r></w:p></w:body>"))
				.path("status").asText()).isEqualTo("PROCESSING");
	}

	@Test
	void disguisedFileReturns415() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("fake.pdf", "This is plain text pretending to be a pdf."))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.code").value("UNSUPPORTED_DOCUMENT_TYPE"));
	}

	@Test
	void unsupportedExtensionReturns415() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("notes.exe", "Some text"))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isUnsupportedMediaType());
	}

	@Test
	void emptyFileReturns400() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("empty.txt", ""))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("EMPTY_DOCUMENT"));
	}

	@Test
	void missingFilePartReturns400() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isBadRequest());
	}

	@Test
	void duplicateUploadReturnsSameDocument() throws Exception {
		JsonNode first = upload(TestFiles.textFile("dupe.txt", "Identical bytes"));
		JsonNode second = upload(TestFiles.textFile("dupe.txt", "Identical bytes"));

		assertThat(second.path("id").asText()).isEqualTo(first.path("id").asText());
		assertThat(second.path("duplicate").asBoolean()).isTrue();
		assertThat(first.path("duplicate").asBoolean()).isFalse();
	}

	@Test
	void sameBytesInDifferentTenantsAreSeparateDocuments() throws Exception {
		String otherTenant = java.util.UUID.randomUUID().toString();
		JsonNode first = upload(TestFiles.textFile("shared.txt", "Same bytes"));
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("shared.txt", "Same bytes"))
						.header(TENANT_HEADER, otherTenant))
				.andExpect(status().isAccepted())
				.andExpect(result -> {
					JsonNode second = objectMapper.readTree(result.getResponse().getContentAsString());
					assertThat(second.path("id").asText()).isNotEqualTo(first.path("id").asText());
					assertThat(second.path("duplicate").asBoolean()).isFalse();
				});
	}

	@Test
	void customTitleAndCategoryAreStored() throws Exception {
		MvcResult result = mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.pdfFile("fees.pdf", "Fee policy page."))
						.param("title", "Fee Policy 2026")
						.param("category", "fees")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted())
				.andReturn();

		String id = objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asText();
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.get("/api/v1/documents/{id}", id).header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Fee Policy 2026"))
				.andExpect(jsonPath("$.category").value("FEES"));
	}

	@Test
	void invalidCategoryReturns400() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("a.txt", "content"))
						.param("category", "not valid!")
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	private JsonNode upload(org.springframework.mock.web.MockMultipartFile file) throws Exception {
		MvcResult result = mockMvc.perform(multipart("/api/v1/documents")
						.file(file)
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString());
	}
}