package com.example.docnest.ai;

public final class EmbeddingException extends RuntimeException {
    public enum Kind { TRANSIENT, AUTHENTICATION, CONFIGURATION, TIMEOUT, MALFORMED_RESPONSE, DIMENSION_MISMATCH }

    private final Kind kind;

    public EmbeddingException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public EmbeddingException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public Kind getKind() {
        return kind;
    }
}
