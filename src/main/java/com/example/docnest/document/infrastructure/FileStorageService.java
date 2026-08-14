package com.example.docnest.document.infrastructure;

import com.example.docnest.common.TenantId;
import com.example.docnest.document.domain.DocumentId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Tenant/document-scoped local storage. Keys are generated, never client-supplied;
 * filenames are sanitized so path traversal is impossible.
 */
@Service
public class FileStorageService {

	private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

	private final Path root;

	public FileStorageService(Path uploadDir) {
		this.root = uploadDir;
	}

	public StoredFile store(Path source, TenantId tenantId, DocumentId documentId, String originalFilename) {
		String safeName = sanitizeFilename(originalFilename);
		Path targetDir = root.resolve(tenantId.toString()).resolve(documentId.toString());
		try {
			Files.createDirectories(targetDir);
			Path target = targetDir.resolve(safeName);
			Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
			String storageKey = tenantId + "/" + documentId + "/" + safeName;
			return new StoredFile(storageKey, target);
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to store uploaded file", e);
		}
	}

	public Optional<Path> resolve(String storageKey) {
		Path path = root.resolve(storageKey).normalize();
		if (!path.startsWith(root.normalize())) {
			log.warn("Rejected storage key escaping root: {}", storageKey);
			return Optional.empty();
		}
		return Files.exists(path) ? Optional.of(path) : Optional.empty();
	}

	public void delete(String storageKey) {
		try {
			resolve(storageKey).ifPresent(p -> {
				try {
					Files.deleteIfExists(p);
					Path parent = p.getParent();
					if (parent != null) {
						Files.deleteIfExists(parent);
					}
				} catch (IOException e) {
					log.warn("Failed to delete stored file for key {}: {}", storageKey, e.getMessage());
				}
			});
		} catch (Exception e) {
			log.warn("Failed to delete stored file for key {}: {}", storageKey, e.getMessage());
		}
	}

	private static String sanitizeFilename(String filename) {
		String safe = filename == null ? "file" : filename.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
		safe = safe.replaceAll("^\\.+", "").trim();
		if (safe.isBlank()) {
			safe = "file";
		}
		if (safe.length() > 255) {
			int dot = safe.lastIndexOf('.');
			if (dot > 0) {
				safe = safe.substring(0, 250) + safe.substring(dot);
			} else {
				safe = safe.substring(0, 255);
			}
		}
		return safe;
	}

	public record StoredFile(String storageKey, Path path) {
	}
}