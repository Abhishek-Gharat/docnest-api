package com.example.docnest.chat;

import java.util.List;

public record ChatResponse(String conversationId, String messageId, String answer,
        boolean refused, List<CitationResponse> citations, Usage usage) { }
