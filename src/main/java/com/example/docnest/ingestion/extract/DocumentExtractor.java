package com.example.docnest.ingestion.extract;

import com.example.docnest.document.domain.DocumentType;

import java.nio.file.Path;
import java.util.List;

public interface DocumentExtractor {

	DocumentType supports();

	List<ExtractedSegment> extract(Path file, DocumentType type);
}