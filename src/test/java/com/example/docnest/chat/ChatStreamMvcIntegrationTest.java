package com.example.docnest.chat;

import com.example.docnest.AbstractIntegrationTest;
import com.example.docnest.ai.ConfiguredEmbeddingGateway;
import com.example.docnest.common.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class ChatStreamMvcIntegrationTest extends AbstractIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired ConfiguredEmbeddingGateway gateway;

    @Test
    void streamEmitsStartTokensUsageThenCompleteWithCitations() throws Exception {
        seedEvidence();

        List<SseEvent> events = stream("{\"question\":\"The late fee for term two is five hundred rupees?\"}");

        assertThat(events).isNotEmpty();
        assertThat(events.getFirst().name()).isEqualTo("start");
        assertThat(events).filteredOn(e -> e.name().equals("token")).isNotEmpty();
        assertThat(events).filteredOn(e -> e.name().equals("usage")).singleElement().satisfies(e -> {
            assertThat(e.data()).contains("\"inputTokens\"");
            assertThat(e.data()).contains("\"outputTokens\"");
        });
        SseEvent complete = events.stream().filter(e -> e.name().equals("complete")).findFirst().orElseThrow();
        assertThat(complete.data()).contains("\"refused\":false");
        assertThat(complete.data()).contains("\"citations\":");
        assertThat(events.indexOf(complete)).isEqualTo(events.size() - 1);
    }

    @Test
    void streamEmitsRefusalWithoutTokensWhenNoEvidenceMatches() throws Exception {
        List<SseEvent> events = stream("{\"question\":\"Something completely unknown?\"}");

        assertThat(events.getFirst().name()).isEqualTo("start");
        assertThat(events).filteredOn(e -> e.name().equals("token")).isEmpty();
        SseEvent complete = events.stream().filter(e -> e.name().equals("complete")).findFirst().orElseThrow();
        assertThat(complete.data()).contains("\"refused\":true");
        assertThat(complete.data()).contains("\"citations\":[]");
        assertThat(events.indexOf(complete)).isEqualTo(events.size() - 1);
    }

    private List<SseEvent> stream(String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/chat/stream")
                        .header("X-Tenant-Id", tenantId)
                        .contentType("application/json")
                        .content(body))
                .andReturn();
        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10))
                .untilAsserted(() -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsString()).isNotBlank());
        String sse = result.getResponse().getContentAsString();
        List<SseEvent> events = new ArrayList<>();
        for (String block : sse.split("\n\n")) {
            if (block.isBlank()) continue;
            String name = null, data = "";
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) name = line.substring(6).trim();
                if (line.startsWith("data:")) data = data + line.substring(5);
            }
            if (name != null) events.add(new SseEvent(name, data));
        }
        return events;
    }

    private void seedEvidence() {
        TenantId tenant = new TenantId(UUID.fromString(tenantId));
        UUID document = UUID.randomUUID();
        jdbc.update("insert into documents(id,tenant_id,title,category,filename,media_type,content_hash,size_bytes,status,error_message,chunk_count,storage_key,created_at,updated_at) values(?,?,?,?,?,?,?,?,?::document_status,null,0,?,?,?)",
                document, tenant.value(), "Fee policy", "FEES", document + ".txt", "text/plain",
                document.toString().replace("-", "") + document.toString().replace("-", ""), 1L, "READY",
                document.toString(), Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
        String content = "The late fee for term two is five hundred rupees.";
        float[] vector = gateway.embed(List.of(content)).getFirst();
        UUID chunk = UUID.randomUUID();
        jdbc.update("insert into document_chunks(id,document_id,tenant_id,chunk_index,content,page_number,section,token_count,embedding,created_at) values(?,?,?,?,?,?,?,1,?::vector,?)",
                chunk, document, tenant.value(), 0, content, 1, "Term 2", literal(vector), Timestamp.from(Instant.now()));
    }

    private static String literal(float[] value) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < value.length; i++) { if (i > 0) out.append(','); out.append(value[i]); }
        return out.append(']').toString();
    }

    private record SseEvent(String name, String data) { }
}
