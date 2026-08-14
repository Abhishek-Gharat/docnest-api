package com.example.docnest.document.api;

import java.util.List;

public record DocumentPageResponse(
		List<DocumentSummary> content,
		int page,
		int size,
		long totalElements,
		int totalPages) {
}