package com.example.docnest.chat;

import java.util.List;

public record ConversationResponse(
        String conversationId,
        String category,
        String createdAt,
        String updatedAt,
        List<MessageResponse> messages
) {
    public record MessageResponse(
            String messageId,
            String role,
            String content,
            boolean refused,
            String createdAt,
            List<CitationResponse> citations
    ) {}
}
