package com.example.docnest.ai;

import com.example.docnest.common.config.AppProperties;
import org.springframework.stereotype.Component;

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
        double[] accumulator = new double[dimensions];
        String normalized = text.toLowerCase();
        for (int i = 0; i + 3 <= normalized.length(); i++) {
            int hash = normalized.substring(i, i + 3).hashCode();
            int index = Math.floorMod(hash, dimensions);
            accumulator[index] += (hash & 1) == 0 ? 1 : -1;
        }
        double norm = 0;
        for (double value : accumulator) {
            norm += value * value;
        }
        norm = Math.sqrt(norm);
        float[] result = new float[dimensions];
        if (norm == 0) {
            return result;
        }
        for (int i = 0; i < dimensions; i++) {
            result[i] = (float) (accumulator[i] / norm);
        }
        return result;
    }
}
