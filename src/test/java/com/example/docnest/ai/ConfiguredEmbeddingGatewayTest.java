package com.example.docnest.ai;

import com.example.docnest.common.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConfiguredEmbeddingGatewayTest {

	private final ConfiguredEmbeddingGateway gateway = new ConfiguredEmbeddingGateway(
			new AppProperties(null, new AppProperties.Ai("deterministic", "deterministic-local", 1536), null,
					new AppProperties.Retrieval(5, 0.20), null,
					new AppProperties.Resilience(3, 200L, 5, 30000L)));

	@Test
	void similarTextsScoreHigherThanUnrelatedTexts() {
		float[] chunk = gateway.embed(List.of("The late fee for term 2 is Rs 500 after 10 days.")).getFirst();
		float[] relatedQuestion = gateway.embed(List.of("What is the late fee for term 2?")).getFirst();
		float[] unrelated = gateway.embed(List.of("Who won the cricket World Cup?")).getFirst();

		double related = cosine(chunk, relatedQuestion);
		double unrelatedScore = cosine(chunk, unrelated);

		assertThat(related).isGreaterThan(0.2);
		assertThat(unrelatedScore).isLessThan(related);
		assertThat(unrelatedScore).isLessThan(0.25);
	}

	private static double cosine(float[] a, float[] b) {
		double dot = 0;
		for (int i = 0; i < a.length; i++) {
			dot += a[i] * b[i];
		}
		return dot;
	}
}
