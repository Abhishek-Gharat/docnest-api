package com.example.docnest.chat;

import com.example.docnest.ai.ChatException;
import com.example.docnest.common.GatewayCircuitBreaker;
import com.example.docnest.common.RetryTemplate;
import com.example.docnest.common.config.AppProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * Decorator that wraps the configured ChatGateway with retry + circuit breaker.
 */
@Primary
@Component
public class ResilientChatGateway implements ChatGateway {

    private final ChatGateway delegate;
    private final RetryTemplate retry;
    private final GatewayCircuitBreaker circuitBreaker;

    public ResilientChatGateway(ConfiguredChatGateway delegate, AppProperties properties) {
        this.delegate = delegate;
        var r = properties.resilience();
        this.retry = new RetryTemplate(r.maxRetries(), r.retryBackoffMs(), ResilientChatGateway::isTransient);
        this.circuitBreaker = new GatewayCircuitBreaker("chat", r.cbFailureThreshold(), r.cbOpenWindowMs());
    }

    @Override
    public String complete(String prompt) {
        return circuitBreaker.execute(() -> retry.execute(() -> delegate.complete(prompt)));
    }

    @Override
    public void stream(String prompt, Consumer<String> chunks) {
        circuitBreaker.execute(() -> {
            delegate.stream(prompt, chunks);
            return null;
        });
    }

    private static boolean isTransient(Exception e) {
        return e instanceof ChatException ce &&
                (ce.kind() == ChatException.Kind.TRANSIENT || ce.kind() == ChatException.Kind.TIMEOUT);
    }
}
