package com.example.docnest.document.api;

public record UploadResponse(
		String id,
		String status,
		boolean duplicate,
		String statusUrl) {
}