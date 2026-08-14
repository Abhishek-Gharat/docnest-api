package com.example.docnest.ai;

import com.example.docnest.common.GatewayCircuitBreaker;
import com.example.docnest.common.RetryTemplate;
import com.example.docnest.common.config.AppProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Decorator that wraps the configured EmbeddingGateway with retry + circuit breaker.
 */
@Primary
@Component
public class ResilientEmbeddingGateway implements EmbeddingGateway {

    private final EmbeddingGateway delegate;
    private final RetryTemplate retry;
    private final GatewayCircuitBreaker circuitBreaker;

    public ResilientEmbeddingGateway(ConfiguredEmbeddingGateway delegate, AppProperties properties) {
        this.delegate = delegate;
        var r = properties.resilience();
        this.retry = new RetryTemplate(r.maxRetries(), r.retryBackoffMs(), ResilientEmbeddingGateway::isTransient);
        this.circuitBreaker = new GatewayCircuitBreaker("embedding", r.cbFailureThreshold(), r.cbOpenWindowMs());
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        return circuitBreaker.execute(() -> retry.execute(() -> delegate.embed(texts)));
    }

    private static boolean isTransient(Exception e) {
        if (e instanceof EmbeddingException ee) {
            return ee.getKind() == EmbeddingException.Kind.TRANSIENT ||
                   ee.getKind() == EmbeddingException.Kind.TIMEOUT;
        }
        return false;
    }
}
