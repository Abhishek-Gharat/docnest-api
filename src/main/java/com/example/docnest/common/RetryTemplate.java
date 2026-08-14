package com.example.docnest.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Simple exponential-backoff retry with a retryable-predicate.
 * No external dependencies.
 */
public final class RetryTemplate {

    private static final Logger log = LoggerFactory.getLogger(RetryTemplate.class);

    private final int maxRetries;
    private final long backoffMs;
    private final Predicate<Exception> retryable;

    public RetryTemplate(int maxRetries, long backoffMs, Predicate<Exception> retryable) {
        this.maxRetries = maxRetries;
        this.backoffMs = backoffMs;
        this.retryable = retryable;
    }

    public <T> T execute(Supplier<T> action) {
        Exception last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                return action.get();
            } catch (Exception e) {
                last = e;
                if (attempt < maxRetries && retryable.test(e)) {
                    long delay = backoffMs * (1L << attempt);
                    log.warn("Retry attempt {}/{} after {}ms due to: {}", attempt + 1, maxRetries, delay, e.getMessage());
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                } else {
                    break;
                }
            }
        }
        if (last instanceof RuntimeException re) throw re;
        throw new RuntimeException(last);
    }
}
