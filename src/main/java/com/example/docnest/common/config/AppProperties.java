package com.example.docnest.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(@Valid Upload upload, @Valid Ai ai, @Valid Ingestion ingestion,
		@Valid Retrieval retrieval, @Valid Chat chat, @Valid Resilience resilience) {

	public record Upload(String dir, long maxSizeBytes) {
	}

	public record Ai(@NotBlank String provider, @NotBlank String embeddingModel,
			@Min(1536) @Max(1536) int embeddingDimensions) {
		@AssertTrue(message = "app.ai.provider must select a configured provider")
		public boolean isProviderEnabled() {
			return !"disabled".equalsIgnoreCase(provider);
		}
	}

	public record Ingestion(@Min(1) int workers, @Min(0) int queueCapacity, @Min(1) int maxAttempts,
			@Min(1) @Max(256) int embeddingBatchSize, @NotNull Duration recoveryGrace,
			@Min(1) @Max(1000) int recoveryPageSize) {
		@AssertTrue(message = "app.ingestion.recovery-grace must be positive")
		public boolean isRecoveryGracePositive() {
			return recoveryGrace != null && !recoveryGrace.isZero() && !recoveryGrace.isNegative();
		}
	}

	public record Retrieval(@Min(1) @Max(50) int topK,
			@jakarta.validation.constraints.DecimalMin("0.0")
			@jakarta.validation.constraints.DecimalMax("1.0") double minSimilarity) { }

	public record Chat(@NotBlank String provider, @NotBlank String refusalMessage,
			@Min(1) @Max(20000) int maxQuestionChars,
			@Min(0) @Max(20) int historyTurns, @Min(0) @Max(10000) int historyTokenBudget) { }

	public record Resilience(
			@Min(0) @Max(5) int maxRetries,
			@Min(100) long retryBackoffMs,
			@Min(1) @Max(20) int cbFailureThreshold,
			@Min(1000) long cbOpenWindowMs
	) { }
}