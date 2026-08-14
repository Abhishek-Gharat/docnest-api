package com.example.docnest.ingestion.application;

import com.example.docnest.ai.EmbeddingException;
import com.example.docnest.ai.EmbeddingGateway;
import com.example.docnest.common.config.AppProperties;
import com.example.docnest.ingestion.chunk.Chunk;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmbeddingBatchServiceTest {
    @Test
    void batchesAndPreservesOrder() {
        AtomicInteger calls = new AtomicInteger();
        EmbeddingGateway gateway = texts -> {
            calls.incrementAndGet();
            return texts.stream().map(t -> vector(Float.parseFloat(t), 1536)).toList();
        };
        EmbeddingBatchService service = new EmbeddingBatchService(gateway, properties(64), new SimpleMeterRegistry());
        List<Chunk> chunks = new ArrayList<>();
        for (int i = 0; i < 65; i++) chunks.add(new Chunk(i, Integer.toString(i), null, null, 1));

        List<float[]> result = service.embed(chunks);

        assertThat(calls).hasValue(2);
        assertThat(result).hasSize(65);
        assertThat(result.get(64)[0]).isEqualTo(64f);
    }

    @Test
    void rejectsCountDimensionAndNonFiniteValues() {
        assertInvalid(texts -> List.of());
        assertInvalid(texts -> List.of(vector(1, 1535)));
        assertInvalid(texts -> List.of(vector(Float.NaN, 1536)));
        assertInvalid(texts -> List.of(vector(Float.POSITIVE_INFINITY, 1536)));
    }

    private static void assertInvalid(EmbeddingGateway gateway) {
        EmbeddingBatchService service = new EmbeddingBatchService(gateway, properties(64), new SimpleMeterRegistry());
        assertThatThrownBy(() -> service.embed(List.of(new Chunk(0, "1", null, null, 1))))
                .isInstanceOf(EmbeddingException.class);
    }

    private static float[] vector(float value, int size) {
        float[] vector = new float[size];
        vector[0] = value;
        return vector;
    }

    private static AppProperties properties(int batch) {
        return new AppProperties(new AppProperties.Upload("x", 1),
                new AppProperties.Ai("deterministic", "test", 1536),
                new AppProperties.Ingestion(1, 1, 3, batch, Duration.ofMinutes(2), 100),
                new AppProperties.Retrieval(5, 0.20),
                new AppProperties.Chat("deterministic", "Insufficient evidence.", 4000, 6, 1500),
                new AppProperties.Resilience(3, 200L, 5, 30000L));
    }
}
