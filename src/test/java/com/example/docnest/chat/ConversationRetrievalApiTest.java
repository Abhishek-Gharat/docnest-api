package com.example.docnest.chat;

import com.example.docnest.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConversationRetrievalApiTest extends AbstractIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    @Test
    void unknownConversationReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/chat/conversations/" + UUID.randomUUID())
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound());
    }

    @Test
    void malformedIdReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/chat/conversations/not-a-uuid")
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void crossTenantConversationReturns404() throws Exception {
        // Create a conversation under a different tenant
        UUID otherTenant = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO conversations(id,tenant_id,category,created_at,updated_at) VALUES(?,?,?,?,?)",
                conversationId, otherTenant, null, now, now);

        // Our tenant should not see it
        mockMvc.perform(get("/api/v1/chat/conversations/" + conversationId)
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isNotFound());
    }

    @Test
    void conversationIsAvailableAtTheBriefPath() throws Exception {
        var postResult = mockMvc.perform(post("/api/v1/chat")
                        .header("X-Tenant-Id", tenantId)
                        .contentType("application/json")
                        .content("{\"question\":\"What is the policy?\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String responseBody = postResult.getResponse().getContentAsString();
        int start = responseBody.indexOf("\"conversationId\":\"") + 18;
        String conversationId = responseBody.substring(start, responseBody.indexOf("\"", start));

        mockMvc.perform(get("/api/v1/conversations/" + conversationId)
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId))
                .andExpect(jsonPath("$.messages.length()").value(2));
        mockMvc.perform(get("/api/v1/conversations/not-a-uuid")
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void conversationRoundTripViaPostThenGet() throws Exception {
        // First create a conversation via POST /api/v1/chat (will be refused since no docs)
        var postResult = mockMvc.perform(post("/api/v1/chat")
                        .header("X-Tenant-Id", tenantId)
                        .contentType("application/json")
                        .content("{\"question\":\"What is the policy?\"}"))
                .andExpect(status().isOk())
                .andReturn();

        // Parse conversationId from JSON response using simple string extraction
        String responseBody = postResult.getResponse().getContentAsString();
        int start = responseBody.indexOf("\"conversationId\":\"") + 18;
        int end = responseBody.indexOf("\"", start);
        String conversationId = responseBody.substring(start, end);

        // Now GET the conversation
        mockMvc.perform(get("/api/v1/chat/conversations/" + conversationId)
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId))
                .andExpect(jsonPath("$.messages").isArray())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].role").value("USER"))
                .andExpect(jsonPath("$.messages[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$.messages[1].refused").value(true));
    }
}
