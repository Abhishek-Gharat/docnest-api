package com.example.docnest.chat;

import java.util.Objects;
import java.util.function.Consumer;

/** Provider-neutral boundary for grounded chat completion. */
public interface ChatGateway {
    String complete(String prompt);
    /** Emits native provider chunks; compatible adapters fall back to one complete chunk. */
    default void stream(String prompt, Consumer<String> chunks) {
        Objects.requireNonNull(chunks, "chunks");
        chunks.accept(complete(prompt));
    }
}
