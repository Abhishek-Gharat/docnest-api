package com.example.docnest.document.application;

import com.example.docnest.common.TenantId;
import com.example.docnest.document.domain.DocumentId;

/**
 * Enqueues an ingestion job for a reserved document. Implemented by the bounded
 * ingestion queue; rejects (throws) when capacity is exhausted.
 */
public interface IngestionJobSubmitter {

	void submit(TenantId tenantId, DocumentId documentId);
}