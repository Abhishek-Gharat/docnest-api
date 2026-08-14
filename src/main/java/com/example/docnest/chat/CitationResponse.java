package com.example.docnest.chat;

public record CitationResponse(String documentId, String title, Integer pageNumber,
        String section, double similarity, String excerpt) { }
