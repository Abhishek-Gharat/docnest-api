package com.example.docnest.chat;

/**
 * Token and cost usage for one chat turn. Tokens are estimates (characters
 * divided by four) because the bundled deterministic provider is local and
 * free; cost is therefore zero.
 */
public record Usage(int inputTokens, int outputTokens, double estimatedCostUsd) {
}