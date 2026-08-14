package com.example.docnest.common.web;

import com.example.docnest.ai.ChatException;
import com.example.docnest.ai.EmbeddingException;
import com.example.docnest.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;

/**
 * Maps exceptions to RFC 9457 Problem Details. Never leaks stack traces or provider
 * bodies; internal errors carry a generic message plus the correlation id.
 */
@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

	@ExceptionHandler(ApiException.class)
	public ProblemDetail handleApiException(ApiException e, HttpServletRequest request) {
		return toProblem(e.getStatus(), e.getTitle(), e.getDetail(), e.getCode(), request);
	}

	@ExceptionHandler(ApiException.IngestionQueueFullException.class)
	public ResponseEntity<ProblemDetail> handleQueueFull(ApiException.IngestionQueueFullException e,
			HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER, "30")
				.body(toProblem(e.getStatus(), e.getTitle(), e.getDetail(), e.getCode(), request));
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ProblemDetail handleMaxUploadSize(MaxUploadSizeExceededException e, HttpServletRequest request) {
		return toProblem(HttpStatus.PAYLOAD_TOO_LARGE, "Document too large",
				"Uploaded document exceeds the 20 MB limit.", ErrorCodes.DOCUMENT_TOO_LARGE, request);
	}

	@ExceptionHandler(MultipartException.class)
	public ProblemDetail handleMultipart(MultipartException e, HttpServletRequest request) {
		return toProblem(HttpStatus.BAD_REQUEST, "Invalid multipart request",
				"Malformed multipart request.", ErrorCodes.INVALID_REQUEST, request);
	}

	@ExceptionHandler(MissingServletRequestPartException.class)
	public ProblemDetail handleMissingPart(MissingServletRequestPartException e, HttpServletRequest request) {
		return toProblem(HttpStatus.BAD_REQUEST, "Missing file part",
				"A file part named 'file' is required.", ErrorCodes.INVALID_REQUEST, request);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleValidation(MethodArgumentNotValidException e, HttpServletRequest request) {
		return toProblem(HttpStatus.BAD_REQUEST, "Invalid request",
				"Request validation failed.", ErrorCodes.INVALID_REQUEST, request);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ProblemDetail handleNoResource(NoResourceFoundException e, HttpServletRequest request) {
		return toProblem(HttpStatus.NOT_FOUND, "Not found", "Resource not found.",
				"NOT_FOUND", request);
	}

	@ExceptionHandler(ChatException.class)
	public ProblemDetail handleChatProvider(ChatException e, HttpServletRequest request) {
		return providerProblem(e, request);
	}

	@ExceptionHandler(EmbeddingException.class)
	public ProblemDetail handleEmbeddingProvider(EmbeddingException e, HttpServletRequest request) {
		return providerProblem(e, request);
	}

	private ProblemDetail providerProblem(Exception e, HttpServletRequest request) {
		boolean malformed;
		if (e instanceof ChatException ce) {
			malformed = ce.kind() == ChatException.Kind.MALFORMED_RESPONSE;
		} else if (e instanceof EmbeddingException ee) {
			malformed = ee.getKind() == EmbeddingException.Kind.MALFORMED_RESPONSE
					|| ee.getKind() == EmbeddingException.Kind.DIMENSION_MISMATCH;
		} else {
			malformed = false;
		}
		if (malformed) {
			return toProblem(HttpStatus.BAD_GATEWAY, "Invalid model response",
					"The model provider returned a malformed response.", ErrorCodes.MODEL_RESPONSE_INVALID, request);
		}
		return toProblem(HttpStatus.SERVICE_UNAVAILABLE, "Model provider unavailable",
				"The model provider could not serve the request; retry later.", ErrorCodes.MODEL_PROVIDER_UNAVAILABLE,
				request);
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception e, HttpServletRequest request) {
		log.error("Unhandled error for {}", request.getRequestURI(), e);
		return toProblem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
				"An unexpected error occurred.", ErrorCodes.INTERNAL_ERROR, request);
	}

	private ProblemDetail toProblem(HttpStatus status, String title, String detail, String code,
			HttpServletRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setType(URI.create("https://example.local/problems/" + code.toLowerCase()));
		problem.setInstance(URI.create(request.getRequestURI()));
		problem.setProperty("code", code);
		problem.setProperty("correlationId", CorrelationContext.get());
		return problem;
	}
}