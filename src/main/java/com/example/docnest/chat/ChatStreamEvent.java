package com.example.docnest.chat;

import java.util.List;

public sealed interface ChatStreamEvent permits ChatStreamEvent.Start, ChatStreamEvent.Token, ChatStreamEvent.Complete, ChatStreamEvent.Usage, ChatStreamEvent.Error {
    record Start(String conversationId, String correlationId) implements ChatStreamEvent { }
    record Token(String content) implements ChatStreamEvent { }
    record Complete(String conversationId, String messageId, String answer, boolean refused, List<CitationResponse> citations, String correlationId) implements ChatStreamEvent { }
    record Usage(int inputTokens, int outputTokens, double estimatedCostUsd) implements ChatStreamEvent { }
    record Error(String code, String message, String correlationId) implements ChatStreamEvent { }
}
