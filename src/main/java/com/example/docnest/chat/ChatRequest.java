package com.example.docnest.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(@NotBlank @Size(max = 20000) String question,
        @Size(max = 50) String category, String conversationId) { }
