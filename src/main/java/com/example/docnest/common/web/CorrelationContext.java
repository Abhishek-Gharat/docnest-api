package com.example.docnest.common.web;

/**
 * Correlation id of the current request. Populated by {@link CorrelationFilter}.
 */
public final class CorrelationContext {

	private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

	private CorrelationContext() {
	}

	public static void set(String correlationId) {
		CURRENT.set(correlationId);
	}

	public static String get() {
		return CURRENT.get();
	}

	public static void clear() {
		CURRENT.remove();
	}
}