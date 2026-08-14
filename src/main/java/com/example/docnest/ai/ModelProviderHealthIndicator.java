package com.example.docnest.ai;

import com.example.docnest.common.config.AppProperties;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.stereotype.Component;

/**
 * Reports the configured model provider status without making any network call
 * or spending tokens. Unknown providers are DOWN so the outage is visible on
 * the health endpoint before the first chat request.
 */
@Component
public class ModelProviderHealthIndicator implements HealthIndicator {

	private final AppProperties properties;

	public ModelProviderHealthIndicator(AppProperties properties) {
		this.properties = properties;
	}

	@Override
	public Health health() {
		boolean embedding = "deterministic".equalsIgnoreCase(properties.ai().provider());
		boolean chat = "deterministic".equalsIgnoreCase(properties.chat().provider());
		return Health.status(embedding && chat ? Status.UP : Status.DOWN)
				.withDetail("embeddingProvider", properties.ai().provider())
				.withDetail("chatProvider", properties.chat().provider())
				.build();
	}
}