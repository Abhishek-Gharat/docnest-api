package com.example.docnest.document.api;

import com.example.docnest.document.domain.Document;

import java.time.OffsetDateTime;

public record DocumentSummary(
		String id,
		String title,
		String category,
		String filename,
		String status,
		int chunkCount,
		long sizeBytes,
		OffsetDateTime uploadedAt) {

	public static DocumentSummary from(Document document) {
		return new DocumentSummary(
				document.id().toString(),
				document.title(),
				document.category(),
				document.filename(),
				document.status().name(),
				document.chunkCount(),
				document.sizeBytes(),
				document.createdAt());
	}
}