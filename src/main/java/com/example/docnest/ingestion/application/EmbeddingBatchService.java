package com.example.docnest.ingestion.application;

import com.example.docnest.ai.EmbeddingException;
import com.example.docnest.ai.EmbeddingGateway;
import com.example.docnest.common.config.AppProperties;
import com.example.docnest.ingestion.chunk.Chunk;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public final class EmbeddingBatchService {
    private final EmbeddingGateway gateway;
    private final AppProperties properties;
    private final MeterRegistry metrics;

    public EmbeddingBatchService(EmbeddingGateway gateway, AppProperties properties, MeterRegistry metrics) {
        this.gateway = gateway;
        this.properties = properties;
        this.metrics = metrics;
    }

    public List<float[]> embed(List<Chunk> chunks) {
        List<float[]> all = new ArrayList<>(chunks.size());
        int batchSize = properties.ingestion().embeddingBatchSize();
        for (int start = 0; start < chunks.size(); start += batchSize) {
            int end = Math.min(start + batchSize, chunks.size());
            List<String> texts = chunks.subList(start, end).stream().map(Chunk::content).toList();
            metrics.summary("docnest.embedding.batch.size").record(texts.size());
            Timer.Sample timer = Timer.start(metrics);
            try {
                List<float[]> returned = gateway.embed(texts);
                validate(returned, texts.size(), properties.ai().embeddingDimensions());
                all.addAll(returned);
                metrics.counter("docnest.embedding.calls", "outcome", "success").increment();
            } catch (RuntimeException e) {
                metrics.counter("docnest.embedding.calls", "outcome", "failure").increment();
                throw e;
            } finally {
                timer.stop(metrics.timer("docnest.embedding.duration"));
            }
        }
        return List.copyOf(all);
    }

    static void validate(List<float[]> vectors, int expectedCount, int dimensions) {
        if (vectors == null || vectors.size() != expectedCount) {
            throw new EmbeddingException(EmbeddingException.Kind.MALFORMED_RESPONSE,
                    "Embedding response count does not match request count");
        }
        for (float[] vector : vectors) {
            if (vector == null || vector.length == 0) {
                throw new EmbeddingException(EmbeddingException.Kind.MALFORMED_RESPONSE,
                        "Embedding response contains an empty vector");
            }
            if (vector.length != dimensions) {
                throw new EmbeddingException(EmbeddingException.Kind.DIMENSION_MISMATCH,
                        "Embedding vector dimension does not match configured dimension");
            }
            for (float value : vector) {
                if (!Float.isFinite(value)) {
                    throw new EmbeddingException(EmbeddingException.Kind.MALFORMED_RESPONSE,
                            "Embedding response contains a non-finite value");
                }
            }
        }
    }
}
