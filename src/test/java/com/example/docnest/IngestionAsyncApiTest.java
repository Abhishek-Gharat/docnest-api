package com.example.docnest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IngestionAsyncApiTest extends AbstractIntegrationTest {

	@Autowired
	ObjectMapper objectMapper;

	@Autowired
	JdbcTemplate jdbcTemplate;

	private JsonNode upload(org.springframework.mock.web.MockMultipartFile file) throws Exception {
		MvcResult result = mockMvc.perform(multipart("/api/v1/documents")
						.file(file)
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString());
	}

	private JsonNode detail(String id) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/v1/documents/{id}", id)
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(result.getResponse().getContentAsString());
	}

	private JsonNode awaitChunks(String id, int expectedChunkCount) throws Exception {
		final JsonNode[] result = new JsonNode[1];
		Awaitility.await().atMost(Duration.ofSeconds(30))
				.pollInterval(Duration.ofMillis(200))
				.until(() -> {
					JsonNode current = detail(id);
					if (current.path("chunkCount").asInt() >= expectedChunkCount) {
						result[0] = current;
						return true;
					}
					return false;
				});
		return result[0];
	}

	private JsonNode awaitFailed(String id) throws Exception {
		final JsonNode[] result = new JsonNode[1];
		Awaitility.await().atMost(Duration.ofSeconds(30))
				.pollInterval(Duration.ofMillis(200))
				.until(() -> {
					JsonNode current = detail(id);
					if ("FAILED".equals(current.path("status").asText())) {
						result[0] = current;
						return true;
					}
					return false;
				});
		return result[0];
	}

	@Test
	void pdfIngestionPersistsPageNumberedChunksInBackground() throws Exception {
		JsonNode uploaded = upload(TestFiles.pdfFile("fees.pdf",
				"Fee policy page one.", "Fee policy page two.", "Fee policy page three."));
		String id = uploaded.path("id").asText();

		JsonNode ready = awaitChunks(id, 3);
		assertThat(ready.path("status").asText()).isEqualTo("PROCESSING");
		assertThat(ready.path("chunkCount").asInt()).isEqualTo(3);

		var pages = jdbcTemplate.queryForList(
				"SELECT page_number FROM document_chunks WHERE document_id = ? ORDER BY chunk_index",
				UUID.fromString(id));
		assertThat(pages).extracting(p -> p.get("page_number"))
				.containsExactly(1, 2, 3);
	}

	@Test
	void fiftyPagePdfIngestsWhileHealthStaysResponsive() throws Exception {
		String[] pages = new String[50];
		for (int i = 0; i < 50; i++) {
			pages[i] = "Policy page number " + (i + 1) + " content.";
		}
		JsonNode uploaded = upload(TestFiles.pdfFile("large.pdf", pages));

		mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

		JsonNode ready = awaitChunks(uploaded.path("id").asText(), 50);
		assertThat(ready.path("chunkCount").asInt()).isEqualTo(50);
	}

	@Test
	void textIngestionUsesNullPages() throws Exception {
		JsonNode uploaded = upload(TestFiles.textFile("notes.txt", "Paragraph one.\n\nParagraph two."));
		String id = uploaded.path("id").asText();

		awaitChunks(id, 1);

		var rows = jdbcTemplate.queryForList(
				"SELECT page_number FROM document_chunks WHERE document_id = ?", UUID.fromString(id));
		assertThat(rows).allMatch(r -> r.get("page_number") == null);
	}

	@Test
	void markdownSectionsArePersistedOnChunks() throws Exception {
		String body = "# Fee Policy\n\n" + "Fees are charged per term. ".repeat(300)
				+ "\n\n## Term 2\n\n" + "The late fee for term 2 is 40 dollars. ".repeat(300);
		JsonNode uploaded = upload(TestFiles.markdownFile("policy.md", body));
		String id = uploaded.path("id").asText();

		awaitChunks(id, 2);

		var sections = jdbcTemplate.queryForList(
				"SELECT section FROM document_chunks WHERE document_id = ? ORDER BY chunk_index",
				UUID.fromString(id));
		assertThat(sections).extracting(s -> s.get("section"))
				.contains("Fee Policy", "Term 2");
	}

	@Test
	void whitespaceOnlyFileFailsWithNoExtractableText() throws Exception {
		JsonNode uploaded = upload(TestFiles.textFile("blank.txt", "   \n\n  "));
		JsonNode failed = awaitFailed(uploaded.path("id").asText());

		assertThat(failed.path("status").asText()).isEqualTo("FAILED");
		assertThat(failed.path("errorReason").asText()).isEqualTo("NO_EXTRACTABLE_TEXT");
	}

	@Test
	void binaryDisguisedAsTextFailsCleanly() throws Exception {
		byte[] notUtf8 = new byte[] { (byte) 0xC3, 0x28, 0x41, 0x41, 0x41, 0x41, 0x41 };
		org.springframework.mock.web.MockMultipartFile file =
				new org.springframework.mock.web.MockMultipartFile("file", "data.txt", "text/plain", notUtf8);
		JsonNode uploaded = upload(file);
		JsonNode failed = awaitFailed(uploaded.path("id").asText());

		assertThat(failed.path("errorReason").asText()).isEqualTo("BINARY_CONTENT");
	}

	@Test
	void encryptedPdfFailsWithClearReason() throws Exception {
		org.apache.pdfbox.pdmodel.PDDocument document = new org.apache.pdfbox.pdmodel.PDDocument();
		document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
		org.apache.pdfbox.pdmodel.encryption.AccessPermission permission =
				new org.apache.pdfbox.pdmodel.encryption.AccessPermission();
		org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy policy =
				new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy(
						"owner-pass", "user-pass", permission);
		policy.setEncryptionKeyLength(128);
		document.protect(policy);
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		document.save(out);
		document.close();
		org.springframework.mock.web.MockMultipartFile file =
				new org.springframework.mock.web.MockMultipartFile("file", "locked.pdf", "application/pdf",
						out.toByteArray());

		JsonNode uploaded = upload(file);
		JsonNode failed = awaitFailed(uploaded.path("id").asText());
		assertThat(failed.path("errorReason").asText()).isEqualTo("ENCRYPTED_PDF");
	}

	@Test
	void duplicateUploadDoesNotDuplicateChunks() throws Exception {
		JsonNode first = upload(TestFiles.textFile("same.txt", "One page. Two pages."));
		JsonNode second = upload(TestFiles.textFile("same.txt", "One page. Two pages."));

		assertThat(second.path("duplicate").asBoolean()).isTrue();
		assertThat(second.path("id").asText()).isEqualTo(first.path("id").asText());

		awaitChunks(first.path("id").asText(), 1);

		Long rows = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM document_chunks WHERE document_id = ?",
				Long.class, UUID.fromString(first.path("id").asText()));
		assertThat(rows).isEqualTo(1);
	}
}