package com.example.docnest.ingestion.application;

import com.example.docnest.common.TenantId;
import com.example.docnest.document.domain.Document;
import com.example.docnest.document.domain.DocumentId;
import com.example.docnest.document.domain.DocumentType;
import com.example.docnest.document.infrastructure.DocumentRepository;
import com.example.docnest.document.infrastructure.FileStorageService;
import com.example.docnest.ingestion.chunk.Chunk;
import com.example.docnest.ingestion.chunk.RecursiveChunker;
import com.example.docnest.ingestion.extract.ExtractedSegment;
import com.example.docnest.ingestion.extract.ExtractionException;
import com.example.docnest.ingestion.extract.ExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Ingestion worker: claims the document with a conditional update, extracts, chunks,
 * and persists chunks in one transaction. Status stays PROCESSING until the embedding
 * phase performs the READY transition (ADR-002); extraction failures mark FAILED.
 */
@Component
public class IngestionWorker {

	private static final Logger log = LoggerFactory.getLogger(IngestionWorker.class);

	private final DocumentRepository repository;
	private final FileStorageService storage;
	private final ExtractionService extraction;
	private final RecursiveChunker chunker;

	public IngestionWorker(DocumentRepository repository, FileStorageService storage,
			ExtractionService extraction, RecursiveChunker chunker) {
		this.repository = repository;
		this.storage = storage;
		this.extraction = extraction;
		this.chunker = chunker;
	}

	public void ingest(IngestionJob job) {
		MDC.put("correlationId", job.correlationId());
		MDC.put("tenantId", job.tenantId().toString());
		MDC.put("documentId", job.documentId().toString());
		try {
			if (!repository.claimForIngestion(job.tenantId(), job.documentId(), job.attempt())) {
				log.debug("Skipping job {}: document no longer claimable", job.documentId());
				return;
			}
			Optional<Document> found = repository.findById(job.tenantId(), job.documentId());
			if (found.isEmpty()) {
				return;
			}
			Document document = found.get();
			Optional<Path> file = storage.resolve(document.storageKey());
			if (file.isEmpty()) {
				fail(job, "STORAGE_FILE_MISSING");
				return;
			}
			List<ExtractedSegment> segments = extraction.extract(file.get(), typeOf(document));
			List<Chunk> chunks = chunker.chunk(segments);
			if (chunks.isEmpty()) {
				fail(job, "NO_EXTRACTABLE_TEXT");
				return;
			}
			repository.replaceChunks(job.tenantId(), job.documentId(), chunks.stream()
					.map(c -> new DocumentRepository.ChunkRow(UUID.randomUUID(), c.index(), c.content(),
							c.pageNumber(), c.section(), c.tokenCount()))
					.toList());
			log.info("Ingested document {}: {} chunks", job.documentId(), chunks.size());
		} catch (ExtractionException e) {
			fail(job, e.getCode());
		} catch (Exception e) {
			log.error("Ingestion failed for {}", job.documentId(), e);
			fail(job, "INTERNAL_INGESTION_ERROR");
		} finally {
			MDC.clear();
		}
	}

	private void fail(IngestionJob job, String reason) {
		boolean updated = repository.markFailed(job.tenantId(), job.documentId(), reason);
		log.warn("Document {} marked FAILED with reason {}", job.documentId(), reason);
		if (!updated) {
			log.debug("Document {} was not in PROCESSING state; skip FAILED transition", job.documentId());
		}
	}

	private static DocumentType typeOf(Document document) {
		for (DocumentType type : DocumentType.values()) {
			if (type.mediaType().equals(document.mediaType())) {
				return type;
			}
		}
		return DocumentType.TXT;
	}
}