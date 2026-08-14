package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Routes extraction by document type. PDF always goes through the page-preserving
 * extractor; TXT and Markdown share the strict-UTF-8 text extractor.
 */
@Service
public class ExtractionService {

	private final Map<DocumentType, DocumentExtractor> extractors;

	public ExtractionService(List<DocumentExtractor> extractors, PlainTextExtractor textExtractor) {
		this.extractors = extractors.stream()
				.collect(Collectors.toMap(DocumentExtractor::supports, Function.identity()));
		this.extractors.put(DocumentType.MARKDOWN, textExtractor);
	}

	public List<ExtractedSegment> extract(Path file, DocumentType type) {
		DocumentExtractor extractor = extractors.get(type);
		if (extractor == null) {
			throw new ExtractionException("UNSUPPORTED_TYPE", "No extractor for type " + type);
		}
		return extractor.extract(file, type);
	}
}