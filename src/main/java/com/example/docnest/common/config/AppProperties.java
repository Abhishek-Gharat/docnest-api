package com.example.docnest.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
		Upload upload,
		Ingestion ingestion) {

	public record Upload(String dir, long maxSizeBytes) {
	}

	public record Ingestion(int workers, int queueCapacity, int maxAttempts) {
	}
}