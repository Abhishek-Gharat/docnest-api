package com.example.docnest.ingestion.chunk;

public record Chunk(int index, String content, Integer pageNumber, String section, int tokenCount) {
}