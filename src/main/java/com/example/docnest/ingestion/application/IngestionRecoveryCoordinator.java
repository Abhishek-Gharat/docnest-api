package com.example.docnest.ingestion.application;

import com.example.docnest.common.config.AppProperties;
import com.example.docnest.document.infrastructure.DocumentRepository;
import com.example.docnest.document.infrastructure.FileStorageService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.UUID;

@Component
public final class IngestionRecoveryCoordinator {
    private static final Logger log = LoggerFactory.getLogger(IngestionRecoveryCoordinator.class);
    private final DocumentRepository repository;
    private final FileStorageService storage;
    private final IngestionQueue queue;
    private final AppProperties properties;
    private final MeterRegistry metrics;

    public IngestionRecoveryCoordinator(DocumentRepository repository, FileStorageService storage,
            IngestionQueue queue, AppProperties properties, MeterRegistry metrics) {
        this.repository = repository;
        this.storage = storage;
        this.queue = queue;
        this.properties = properties;
        this.metrics = metrics;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        var candidates = repository.findStaleProcessing(
                OffsetDateTime.now().minus(properties.ingestion().recoveryGrace()),
                properties.ingestion().recoveryPageSize());
        metrics.counter("docnest.ingestion.recovery", "outcome", "candidate").increment(candidates.size());
        for (var candidate : candidates) {
            if (storage.resolve(candidate.storageKey()).isEmpty()) {
                repository.markFailed(candidate.tenantId(), candidate.documentId(), "STORAGE_FILE_MISSING");
                metrics.counter("docnest.ingestion.recovery", "outcome", "failed").increment();
            } else if (candidate.ingestionAttempt() >= properties.ingestion().maxAttempts()) {
                repository.markFailed(candidate.tenantId(), candidate.documentId(), "INGESTION_ATTEMPTS_EXHAUSTED");
                metrics.counter("docnest.ingestion.recovery", "outcome", "failed").increment();
            } else if (queue.submit(new IngestionJob(candidate.tenantId(), candidate.documentId(),
                    UUID.randomUUID().toString(), candidate.ingestionAttempt()))) {
                metrics.counter("docnest.ingestion.recovery", "outcome", "requeued").increment();
            } else {
                log.warn("Recovery queue full; durable document {} remains PROCESSING", candidate.documentId());
                break;
            }
        }
    }
}
