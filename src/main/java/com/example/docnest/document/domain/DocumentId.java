package com.example.docnest.document.domain;

import java.util.UUID;

public record DocumentId(UUID value) {

	public static DocumentId random() {
		return new DocumentId(UUID.randomUUID());
	}

	public static DocumentId parse(String raw) {
		return new DocumentId(UUID.fromString(raw));
	}

	@Override
	public String toString() {
		return value.toString();
	}
}