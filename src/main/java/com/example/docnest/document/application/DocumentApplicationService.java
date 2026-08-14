package com.example.docnest.document.application;

import com.example.docnest.common.ApiException;
import com.example.docnest.common.TenantId;
import com.example.docnest.common.config.AppProperties;
import com.example.docnest.document.domain.Document;
import com.example.docnest.document.domain.DocumentId;
import com.example.docnest.document.domain.DocumentStatus;
import com.example.docnest.document.domain.DocumentType;
import com.example.docnest.document.infrastructure.DocumentRepository;
import com.example.docnest.document.infrastructure.FileStorageService;
import com.example.docnest.document.infrastructure.FileTypeDetector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Upload pipeline: stream once to temp counting bytes and SHA-256, validate type from
 * content, store under a generated tenant/document key, reserve a PROCESSING row (TX A),
 * then enqueue ingestion after commit. On queue saturation the reservation and file are
 * compensated so no orphan survives. Duplicates converge on the unique tenant+hash
 * constraint.
 */
@Service
public class DocumentApplicationService {

	private static final Logger log = LoggerFactory.getLogger(DocumentApplicationService.class);
	private static final String OCTET_STREAM = "application/octet-stream";

	private final DocumentRepository repository;
	private final FileStorageService storage;
	private final FileTypeDetector typeDetector;
	private final AppProperties properties;
	private final TransactionTemplate transactionTemplate;
	private final IngestionJobSubmitter jobSubmitter;

	public DocumentApplicationService(DocumentRepository repository, FileStorageService storage,
			FileTypeDetector typeDetector, AppProperties properties,
			TransactionTemplate transactionTemplate, IngestionJobSubmitter jobSubmitter) {
		this.repository = repository;
		this.storage = storage;
		this.typeDetector = typeDetector;
		this.properties = properties;
		this.transactionTemplate = transactionTemplate;
		this.jobSubmitter = jobSubmitter;
	}

	public UploadResult upload(TenantId tenantId, MultipartFile file, String titleRaw, String categoryRaw) {
		String filename = sanitizeOriginalFilename(file.getOriginalFilename());
		TempUpload temp = streamToTemp(file);
		try {
			Optional<Document> existing = repository.findByTenantAndHash(tenantId, temp.contentHash());
			if (existing.isPresent()) {
				return new UploadResult(existing.get(), true);
			}
			DocumentType type = validateType(filename, file.getContentType(), temp);

			DocumentId documentId = DocumentId.random();
			FileStorageService.StoredFile stored = storage.store(temp.path(), tenantId, documentId, filename);
			Document document = reserve(tenantId, documentId, filename, titleRaw, categoryRaw, temp, stored, type);
			enqueueOrCompensate(tenantId, document);
			return new UploadResult(document, false);
		} catch (DataIntegrityViolationException e) {
			Optional<Document> winner = repository.findByTenantAndHash(tenantId, temp.contentHash());
			if (winner.isPresent()) {
				log.info("Concurrent duplicate upload converged for tenant {}", tenantId);
				return new UploadResult(winner.get(), true);
			}
			throw e;
		} finally {
			deleteQuietly(temp.path());
		}
	}

	public DocumentPage list(TenantId tenantId, int page, int size, DocumentRepository.SortDirection direction) {
		long total = repository.count(tenantId);
		int totalPages = size > 0 ? (int) ((total + size - 1) / size) : 0;
		return new DocumentPage(repository.list(tenantId, page, size, direction), page, size, total, totalPages);
	}

	public Document detail(TenantId tenantId, DocumentId documentId) {
		return repository.findById(tenantId, documentId)
				.orElseThrow(ApiException.DocumentNotFoundException::new);
	}

	public void delete(TenantId tenantId, DocumentId documentId) {
		Document document = detail(tenantId, documentId);
		repository.delete(tenantId, documentId);
		storage.delete(document.storageKey());
	}

	private Document reserve(TenantId tenantId, DocumentId documentId, String filename, String titleRaw,
			String categoryRaw, TempUpload temp, FileStorageService.StoredFile stored, DocumentType type) {
		Document document = new Document(
				documentId, tenantId,
				resolveTitle(titleRaw, filename), Document.normalizeCategory(categoryRaw),
				filename, type.mediaType(), temp.contentHash(), temp.sizeBytes(),
				DocumentStatus.PROCESSING, null, 0, stored.storageKey(), 0,
				OffsetDateTime.now(), OffsetDateTime.now());
		return transactionTemplate.execute(status -> repository.insert(document));
	}

	private void enqueueOrCompensate(TenantId tenantId, Document document) {
		try {
			jobSubmitter.submit(tenantId, document.id());
		} catch (ApiException.IngestionQueueFullException e) {
			repository.delete(tenantId, document.id());
			storage.delete(document.storageKey());
			log.warn("Compensated upload {}: ingestion queue saturated", document.id());
			throw e;
		}
	}

	private TempUpload streamToTemp(MultipartFile file) {
		try {
			Path temp = Files.createTempFile(Path.of(properties.upload().dir()), "upload-", ".tmp");
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			long total = 0;
			try (InputStream in = file.getInputStream(); OutputStream out = Files.newOutputStream(temp)) {
				byte[] buffer = new byte[8192];
				int read;
				while ((read = in.read(buffer)) != -1) {
					total += read;
					if (total > properties.upload().maxSizeBytes()) {
						throw new ApiException.DocumentTooLargeException(
								"Uploaded document exceeds the " + properties.upload().maxSizeBytes() / 1024 / 1024
										+ " MB limit.");
					}
					digest.update(buffer, 0, read);
					out.write(buffer, 0, read);
				}
			}
			if (total == 0) {
				throw new ApiException.EmptyDocumentException("Uploaded file is empty.");
			}
			String hash = HexFormat.of().formatHex(digest.digest());
			FileTypeDetector.DetectedType detected = typeDetector.detect(temp);
			return new TempUpload(temp, total, hash, detected.mimeType());
		} catch (IOException e) {
			throw new ApiException.InvalidRequestException("Failed to read upload: " + e.getMessage());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	private DocumentType validateType(String filename, String declaredMime, TempUpload temp) {
		DocumentType type = DocumentType.fromExtension(filename);
		if (type == null) {
			throw new ApiException.UnsupportedDocumentTypeException(
					"Supported file types are PDF, DOCX, TXT, and Markdown.");
		}
		FileTypeDetector.DetectedType detected = typeDetector.detect(temp.path());
		if (!detected.supported() || !compatible(type, detected.mimeType())) {
			throw new ApiException.UnsupportedDocumentTypeException(
					"File content does not match its declared type.");
		}
		if (declaredMime != null && !declaredMime.isBlank() && !OCTET_STREAM.equals(declaredMime)
				&& !declaredMatches(type, declaredMime, detected.mimeType())) {
			throw new ApiException.UnsupportedDocumentTypeException(
					"Declared media type does not match file content.");
		}
		return type;
	}

	private static boolean declaredMatches(DocumentType type, String declaredMime, String detectedMime) {
		if (declaredMime.equals(detectedMime)) {
			return true;
		}
		return type == DocumentType.MARKDOWN
				&& (declaredMime.equals("text/markdown") || declaredMime.equals("text/plain"))
				&& FileTypeDetector.markdownAccepts(detectedMime);
	}

	private static boolean compatible(DocumentType type, String detectedMime) {
		return switch (type) {
			case PDF -> "application/pdf".equals(detectedMime);
			case DOCX -> type.mediaType().equals(detectedMime);
			case TXT -> "text/plain".equals(detectedMime);
			case MARKDOWN -> FileTypeDetector.markdownAccepts(detectedMime);
		};
	}

	private String resolveTitle(String titleRaw, String filename) {
		if (titleRaw != null && !titleRaw.isBlank()) {
			String title = titleRaw.trim();
			if (title.length() > 300) {
				throw new ApiException.InvalidRequestException("Title must be at most 300 characters.");
			}
			return title;
		}
		String withoutExtension = filename;
		int dot = withoutExtension.lastIndexOf('.');
		if (dot > 0) {
			withoutExtension = withoutExtension.substring(0, dot);
		}
		withoutExtension = withoutExtension.replaceAll("_", " ").trim();
		return withoutExtension.substring(0, Math.min(withoutExtension.length(), 300));
	}

	private static String sanitizeOriginalFilename(String raw) {
		if (raw == null || raw.isBlank()) {
			return "document";
		}
		String safe = raw.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
		return safe.isBlank() ? "document" : safe;
	}

	private static void deleteQuietly(Path path) {
		try {
			Files.deleteIfExists(path);
		} catch (IOException e) {
			log.debug("Could not delete temp file {}: {}", path, e.getMessage());
		}
	}

	public record UploadResult(Document document, boolean duplicate) {
	}

	public record DocumentPage(List<Document> content, int page, int size, long totalElements,
			int totalPages) {
	}

	record TempUpload(Path path, long sizeBytes, String contentHash, String detectedMime) {
	}
}