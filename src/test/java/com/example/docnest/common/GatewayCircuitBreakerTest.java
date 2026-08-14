package com.example.docnest.common;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayCircuitBreakerTest {

    @Test
    void closedStatePassesThrough() {
        var cb = new GatewayCircuitBreaker("test", 3, 30_000);
        assertThat(cb.execute(() -> "ok")).isEqualTo("ok");
        assertThat(cb.getState()).isEqualTo(GatewayCircuitBreaker.State.CLOSED);
    }

    @Test
    void opensAfterThresholdFailures() {
        var cb = new GatewayCircuitBreaker("test", 3, 30_000);
        for (int i = 0; i < 3; i++) {
            try { cb.execute(() -> { throw new RuntimeException("fail"); }); } catch (Exception ignored) {}
        }
        assertThat(cb.getState()).isEqualTo(GatewayCircuitBreaker.State.OPEN);
    }

    @Test
    void openStateThrowsCircuitOpenException() {
        var cb = new GatewayCircuitBreaker("test", 1, 30_000);
        try { cb.execute(() -> { throw new RuntimeException("fail"); }); } catch (Exception ignored) {}
        assertThatThrownBy(() -> cb.execute(() -> "ok"))
                .isInstanceOf(GatewayCircuitBreaker.CircuitOpenException.class);
    }

    @Test
    void halfOpenTransitionsToClosedOnSuccess() throws Exception {
        var cb = new GatewayCircuitBreaker("test", 1, 1);
        try { cb.execute(() -> { throw new RuntimeException("fail"); }); } catch (Exception ignored) {}
        Thread.sleep(5);
        assertThat(cb.execute(() -> "recovered")).isEqualTo("recovered");
        assertThat(cb.getState()).isEqualTo(GatewayCircuitBreaker.State.CLOSED);
    }

    @Test
    void retryTemplateRetriesOnTransientAndSucceeds() {
        var retry = new RetryTemplate(3, 1, e -> e.getMessage().contains("transient"));
        var attempts = new AtomicInteger(0);
        String result = retry.execute(() -> {
            if (attempts.incrementAndGet() < 3) throw new RuntimeException("transient error");
            return "success";
        });
        assertThat(result).isEqualTo("success");
        assertThat(attempts.get()).isEqualTo(3);
    }
}
