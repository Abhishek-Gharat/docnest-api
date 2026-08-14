package com.example.docnest.document.api;

import com.example.docnest.document.domain.Document;

import java.time.OffsetDateTime;

public record DocumentDetail(
		String id,
		String title,
		String category,
		String filename,
		String mediaType,
		String status,
		String errorReason,
		int chunkCount,
		long sizeBytes,
		OffsetDateTime uploadedAt,
		OffsetDateTime updatedAt) {

	public static DocumentDetail from(Document document) {
		return new DocumentDetail(
				document.id().toString(),
				document.title(),
				document.category(),
				document.filename(),
				document.mediaType(),
				document.status().name(),
				document.errorMessage(),
				document.chunkCount(),
				document.sizeBytes(),
				document.createdAt(),
				document.updatedAt());
	}
}