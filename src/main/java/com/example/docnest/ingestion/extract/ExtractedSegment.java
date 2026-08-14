package com.example.docnest.ingestion.extract;

/**
 * One extractable unit of a document. PDFs carry a real 1-based page number; other
 * formats carry null page and an optional nearest-heading section.
 */
public record ExtractedSegment(Integer pageNumber, String section, int ordinal, String text) {
}