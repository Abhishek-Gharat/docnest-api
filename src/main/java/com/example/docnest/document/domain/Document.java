package com.example.docnest.document.domain;

import com.example.docnest.common.ApiException.InvalidRequestException;
import com.example.docnest.common.TenantId;

import java.time.OffsetDateTime;
import java.util.regex.Pattern;

/**
 * Validated metadata for a stored document. Category is a normalized uppercase
 * string matching {@code [A-Z][A-Z0-9_-]*} and is deliberately not a fixed enum.
 */
public record Document(
		DocumentId id,
		TenantId tenantId,
		String title,
		String category,
		String filename,
		String mediaType,
		String contentHash,
		long sizeBytes,
		DocumentStatus status,
		String errorMessage,
		int chunkCount,
		String storageKey,
		int ingestionAttempt,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {

	private static final int MAX_TITLE_LENGTH = 300;
	private static final Pattern CATEGORY_PATTERN = Pattern.compile("[A-Z][A-Z0-9_-]*");

	public Document {
		if (title == null || title.isBlank()) {
			throw new InvalidRequestException("Title must not be blank.");
		}
		if (title.length() > MAX_TITLE_LENGTH) {
			throw new InvalidRequestException("Title must be at most " + MAX_TITLE_LENGTH + " characters.");
		}
		if (category != null && !CATEGORY_PATTERN.matcher(category).matches()) {
			throw new InvalidRequestException(
					"Category must match [A-Z][A-Z0-9_-]* and be at most 50 characters.");
		}
		if (filename == null || filename.isBlank()) {
			throw new InvalidRequestException("Filename must not be blank.");
		}
	}

	/**
	 * Normalizes an optional user-supplied category: trims, uppercases, and validates.
	 */
	public static String normalizeCategory(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String normalized = raw.trim().toUpperCase();
		if (normalized.length() > 50 || !CATEGORY_PATTERN.matcher(normalized).matches()) {
			throw new InvalidRequestException(
					"Category must match [A-Z][A-Z0-9_-]* and be at most 50 characters.");
		}
		return normalized;
	}
}