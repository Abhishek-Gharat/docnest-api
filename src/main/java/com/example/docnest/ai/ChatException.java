package com.example.docnest.ai;

public final class ChatException extends RuntimeException {

    public enum Kind { TRANSIENT, AUTHENTICATION, CONFIGURATION, TIMEOUT, MALFORMED_RESPONSE }

    private final Kind kind;

    public ChatException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
