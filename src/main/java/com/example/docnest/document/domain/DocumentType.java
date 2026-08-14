package com.example.docnest.document.domain;

import java.util.Set;

/**
 * Supported upload formats. Detection uses the file bytes, the file extension, and
 * (when specific) the declared MIME type.
 */
public enum DocumentType {

	PDF("application/pdf", Set.of("pdf")),
	DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", Set.of("docx")),
	TXT("text/plain", Set.of("txt")),
	MARKDOWN("text/markdown", Set.of("md", "markdown"));

	private final String mediaType;
	private final Set<String> extensions;

	DocumentType(String mediaType, Set<String> extensions) {
		this.mediaType = mediaType;
		this.extensions = extensions;
	}

	public String mediaType() {
		return mediaType;
	}

	public Set<String> extensions() {
		return extensions;
	}

	public static DocumentType fromExtension(String filename) {
		String lower = filename.toLowerCase();
		for (DocumentType type : values()) {
			if (type.extensions.stream().anyMatch(lower::endsWith)) {
				return type;
			}
		}
		return null;
	}
}