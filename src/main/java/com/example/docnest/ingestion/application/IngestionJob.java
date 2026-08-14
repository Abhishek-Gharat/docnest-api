package com.example.docnest.ingestion.application;

import com.example.docnest.common.TenantId;
import com.example.docnest.document.domain.DocumentId;

public record IngestionJob(TenantId tenantId, DocumentId documentId, String correlationId, int attempt) {
}