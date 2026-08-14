package com.example.docnest.common;

import com.example.docnest.common.web.ErrorCodes;
import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;
	private final String title;

	public ApiException(HttpStatus status, String code, String title, String detail) {
		super(detail);
		this.status = status;
		this.code = code;
		this.title = title;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getCode() {
		return code;
	}

	public String getTitle() {
		return title;
	}

	public String getDetail() {
		return getMessage();
	}

	public static class InvalidTenantException extends ApiException {
		public InvalidTenantException(String detail) {
			super(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_TENANT, "Invalid tenant", detail);
		}
	}

	public static class InvalidRequestException extends ApiException {
		public InvalidRequestException(String detail) {
			super(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_REQUEST, "Invalid request", detail);
		}
	}

	public static class UnsupportedDocumentTypeException extends ApiException {
		public UnsupportedDocumentTypeException(String detail) {
			super(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCodes.UNSUPPORTED_DOCUMENT_TYPE,
					"Unsupported media type", detail);
		}
	}

	public static class DocumentTooLargeException extends ApiException {
		public DocumentTooLargeException(String detail) {
			super(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCodes.DOCUMENT_TOO_LARGE,
					"Document too large", detail);
		}
	}

	public static class EmptyDocumentException extends ApiException {
		public EmptyDocumentException(String detail) {
			super(HttpStatus.BAD_REQUEST, ErrorCodes.EMPTY_DOCUMENT, "Empty document", detail);
		}
	}

	public static class DocumentNotFoundException extends ApiException {
		public DocumentNotFoundException() {
			super(HttpStatus.NOT_FOUND, ErrorCodes.DOCUMENT_NOT_FOUND, "Document not found",
					"The requested document does not exist or belongs to another tenant.");
		}
		public DocumentNotFoundException(String detail) {
			super(HttpStatus.NOT_FOUND, ErrorCodes.DOCUMENT_NOT_FOUND, "Document not found", detail);
		}
	}

	public static class InvalidSortException extends ApiException {
		public InvalidSortException(String detail) {
			super(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_SORT, "Invalid sort", detail);
		}
	}

	public static class IngestionQueueFullException extends ApiException {
		public IngestionQueueFullException() {
			super(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.INGESTION_QUEUE_FULL,
					"Ingestion capacity exceeded",
					"The ingestion queue is full; retry the upload later.");
		}
	}
}