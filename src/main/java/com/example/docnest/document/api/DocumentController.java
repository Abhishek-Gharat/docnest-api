package com.example.docnest.document.api;

import com.example.docnest.common.ApiException;
import com.example.docnest.common.TenantId;
import com.example.docnest.common.web.TenantContext;
import com.example.docnest.document.application.DocumentApplicationService;
import com.example.docnest.document.domain.Document;
import com.example.docnest.document.domain.DocumentId;
import com.example.docnest.document.infrastructure.DocumentRepository.SortDirection;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

	private final DocumentApplicationService documents;

	public DocumentController(DocumentApplicationService documents) {
		this.documents = documents;
	}

	@PostMapping(consumes = "multipart/form-data")
	public ResponseEntity<UploadResponse> upload(
			@RequestPart("file") MultipartFile file,
			@RequestParam(required = false) String title,
			@RequestParam(required = false) String category) {
		TenantId tenantId = TenantContext.get();
		DocumentApplicationService.UploadResult result = documents.upload(tenantId, file, title, category);
		UploadResponse body = new UploadResponse(
				result.document().id().toString(),
				result.document().status().name(),
				result.duplicate(),
				"/api/v1/documents/" + result.document().id());
		return ResponseEntity.accepted().body(body);
	}

	@GetMapping
	public DocumentPageResponse list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "createdAt,desc") String sort) {
		TenantId tenantId = TenantContext.get();
		if (page < 0) {
			throw new ApiException.InvalidRequestException("Page must be >= 0.");
		}
		if (size < 1 || size > 100) {
			throw new ApiException.InvalidRequestException("Size must be between 1 and 100.");
		}
		SortDirection direction = parseSort(sort);
		DocumentApplicationService.DocumentPage result = documents.list(tenantId, page, size, direction);
		return new DocumentPageResponse(
				result.content().stream().map(DocumentSummary::from).toList(),
				result.page(), result.size(), result.totalElements(), result.totalPages());
	}

	@GetMapping("/{id}")
	public DocumentDetail detail(@PathVariable String id) {
		TenantId tenantId = TenantContext.get();
		Document document = documents.detail(tenantId, parseId(id));
		return DocumentDetail.from(document);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable String id) {
		TenantId tenantId = TenantContext.get();
		documents.delete(tenantId, parseId(id));
		return ResponseEntity.noContent().build();
	}

	private static DocumentId parseId(String raw) {
		try {
			return DocumentId.parse(raw);
		} catch (IllegalArgumentException e) {
			throw new ApiException.DocumentNotFoundException();
		}
	}

	private static SortDirection parseSort(String sort) {
		String[] parts = sort.split(",");
		if (parts.length != 2) {
			throw new ApiException.InvalidSortException("Sort must be of the form field,direction.");
		}
		String field = parts[0].trim();
		if (!"createdAt".equals(field)) {
			throw new ApiException.InvalidSortException("Unsupported sort field: " + field);
		}
		return switch (parts[1].trim().toLowerCase(Locale.ROOT)) {
			case "asc" -> SortDirection.ASC;
			case "desc" -> SortDirection.DESC;
			default -> throw new ApiException.InvalidSortException("Sort direction must be asc or desc.");
		};
	}
}