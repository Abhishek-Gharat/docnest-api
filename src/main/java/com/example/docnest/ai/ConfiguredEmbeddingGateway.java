package com.example.docnest.ai;

import com.example.docnest.common.config.AppProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * Deployment-selected gateway. The deterministic provider is intended for local/test use
 * and never makes a network call. Real provider adapters implement the same boundary.
 */
@Component
public final class ConfiguredEmbeddingGateway implements EmbeddingGateway {
    private final AppProperties properties;

    public ConfiguredEmbeddingGateway(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (!"deterministic".equalsIgnoreCase(properties.ai().provider())) {
            throw new EmbeddingException(EmbeddingException.Kind.CONFIGURATION,
                    "No embedding adapter is configured for the selected provider");
        }
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (String text : texts) {
            vectors.add(vector(text, properties.ai().embeddingDimensions()));
        }
        return List.copyOf(vectors);
    }

    private static float[] vector(String text, int dimensions) {
        try {
            byte[] seed = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            float[] result = new float[dimensions];
            for (int i = 0; i < dimensions; i++) {
                int value = seed[i % seed.length] & 0xff;
                result[i] = (value - 127.5f) / 127.5f;
            }
            return result;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
