package com.example.docnest.ingestion.chunk;

/**
 * Deterministic character-based token estimate: roughly 4 characters per token.
 * Used for chunk sizing until the chosen embedding model's real tokenizer is wired.
 */
public final class TokenEstimator {

	private TokenEstimator() {
	}

	public static int estimate(String text) {
		if (text == null || text.isEmpty()) {
			return 0;
		}
		return (int) Math.ceil(text.length() / 4.0);
	}
}