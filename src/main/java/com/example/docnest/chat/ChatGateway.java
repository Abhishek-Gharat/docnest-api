package com.example.docnest.chat;

/** Provider-neutral boundary for grounded, non-streaming chat completion. */
public interface ChatGateway {
    String complete(String prompt);
}
