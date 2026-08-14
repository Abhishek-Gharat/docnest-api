package com.example.docnest.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Lightweight three-state circuit breaker (CLOSED → OPEN → HALF_OPEN → CLOSED).
 * Thread-safe, no external dependencies.
 */
public final class GatewayCircuitBreaker {

    private static final Logger log = LoggerFactory.getLogger(GatewayCircuitBreaker.class);

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final String name;
    private final int failureThreshold;
    private final long openWindowMs;

    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger failures = new AtomicInteger(0);
    private final AtomicLong openedAt = new AtomicLong(0);

    public GatewayCircuitBreaker(String name, int failureThreshold, long openWindowMs) {
        this.name = name;
        this.failureThreshold = failureThreshold;
        this.openWindowMs = openWindowMs;
    }

    public <T> T execute(Supplier<T> action) {
        State current = state.get();
        if (current == State.OPEN) {
            if (System.currentTimeMillis() - openedAt.get() >= openWindowMs) {
                state.compareAndSet(State.OPEN, State.HALF_OPEN);
                log.info("Circuit breaker [{}] → HALF_OPEN", name);
            } else {
                throw new CircuitOpenException("Circuit breaker [" + name + "] is OPEN");
            }
        }
        try {
            T result = action.get();
            onSuccess();
            return result;
        } catch (CircuitOpenException e) {
            throw e;
        } catch (Exception e) {
            onFailure(e);
            throw e;
        }
    }

    private void onSuccess() {
        failures.set(0);
        if (state.compareAndSet(State.HALF_OPEN, State.CLOSED)) {
            log.info("Circuit breaker [{}] → CLOSED (recovered)", name);
        }
    }

    private void onFailure(Exception e) {
        int count = failures.incrementAndGet();
        log.warn("Circuit breaker [{}] failure #{}: {}", name, count, e.getMessage());
        if (count >= failureThreshold) {
            if (state.compareAndSet(State.CLOSED, State.OPEN) ||
                state.compareAndSet(State.HALF_OPEN, State.OPEN)) {
                openedAt.set(System.currentTimeMillis());
                log.error("Circuit breaker [{}] → OPEN after {} failures", name, count);
            }
        }
    }

    public State getState() { return state.get(); }

    public static final class CircuitOpenException extends RuntimeException {
        public CircuitOpenException(String message) { super(message); }
    }
}
