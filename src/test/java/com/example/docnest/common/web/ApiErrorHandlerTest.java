package com.example.docnest.common.web;

import com.example.docnest.ai.ChatException;
import com.example.docnest.ai.EmbeddingException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiErrorHandlerTest {

	private final ApiErrorHandler handler = new ApiErrorHandler();
	private final HttpServletRequest request = mock(HttpServletRequest.class);

	private ProblemDetail handle(Exception e) {
		when(request.getRequestURI()).thenReturn("/api/v1/chat");
		if (e instanceof ChatException ce) return handler.handleChatProvider(ce, request);
		if (e instanceof EmbeddingException ee) return handler.handleEmbeddingProvider(ee, request);
		throw new IllegalArgumentException("unsupported exception type");
	}

	@Test
	void transientChatFailureMapsTo503ProviderUnavailable() {
		ProblemDetail problem = handle(new ChatException(ChatException.Kind.TRANSIENT, "boom"));
		assertThat(problem.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(problem.getProperties().get("code")).isEqualTo(ErrorCodes.MODEL_PROVIDER_UNAVAILABLE);
	}

	@Test
	void timeoutAndConfigurationMapTo503ProviderUnavailable() {
		assertThat(handle(new ChatException(ChatException.Kind.TIMEOUT, "slow")).getStatus())
				.isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(handle(new ChatException(ChatException.Kind.CONFIGURATION, "misconfigured")).getStatus())
				.isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		assertThat(handle(new EmbeddingException(EmbeddingException.Kind.TRANSIENT, "down")).getStatus())
				.isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
	}

	@Test
	void malformedProviderOutputMapsTo502ResponseInvalid() {
		ProblemDetail problem = handle(new EmbeddingException(EmbeddingException.Kind.MALFORMED_RESPONSE, "garbage"));
		assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY.value());
		assertThat(problem.getProperties().get("code")).isEqualTo(ErrorCodes.MODEL_RESPONSE_INVALID);
		assertThat(handle(new ChatException(ChatException.Kind.MALFORMED_RESPONSE, "garbage")).getStatus())
				.isEqualTo(HttpStatus.BAD_GATEWAY.value());
		assertThat(handle(new EmbeddingException(EmbeddingException.Kind.DIMENSION_MISMATCH, "wrong dims")).getStatus())
				.isEqualTo(HttpStatus.BAD_GATEWAY.value());
	}

	@Test
	void providerDetailNeverLeaksExceptionText() {
		ProblemDetail problem = handle(new ChatException(ChatException.Kind.TRANSIENT, "secret provider body"));
		assertThat(problem.getDetail()).doesNotContain("secret provider body");
	}
}