package com.example.docnest.chat;

import java.util.UUID;

public record RetrievedChunk(UUID chunkId, UUID documentId, String title, String category,
        String content, Integer pageNumber, String section, double similarity) { }
