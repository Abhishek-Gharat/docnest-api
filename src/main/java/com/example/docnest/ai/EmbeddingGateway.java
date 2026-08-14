package com.example.docnest.ai;

import java.util.List;

/** Provider-neutral boundary for embedding text. */
public interface EmbeddingGateway {
    List<float[]> embed(List<String> texts);
}
