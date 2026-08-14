package com.example.docnest.document.infrastructure;

import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;

/**
 * Content-signature detection of supported upload types, backed by Apache Tika.
 * Detection is authoritative over the declared MIME type.
 */
@Component
public class FileTypeDetector {

	private static final String TEXT_MARKDOWN = "text/markdown";
	private static final String TEXT_PLAIN = "text/plain";

	private final Tika tika = new Tika();

	public DetectedType detect(java.nio.file.Path file) {
		String detectedMime;
		try (InputStream in = Files.newInputStream(file)) {
			detectedMime = tika.detect(in);
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to detect file type", e);
		}
		return switch (detectedMime) {
			case "application/pdf" -> new DetectedType("application/pdf", true);
			case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
					new DetectedType("application/vnd.openxmlformats-officedocument.wordprocessingml.document", true);
			case TEXT_PLAIN -> new DetectedType(TEXT_PLAIN, true);
			case TEXT_MARKDOWN -> new DetectedType(TEXT_MARKDOWN, true);
			default -> new DetectedType(detectedMime, false);
		};
	}

	/**
	 * True when a detected plain-text type is acceptable for a Markdown file, which
	 * Tika cannot always distinguish from plain text by bytes alone.
	 */
	public static boolean markdownAccepts(String detectedMime) {
		return TEXT_MARKDOWN.equals(detectedMime) || TEXT_PLAIN.equals(detectedMime);
	}

	public record DetectedType(String mimeType, boolean supported) {
	}
}