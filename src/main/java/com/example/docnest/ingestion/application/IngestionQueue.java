package com.example.docnest.ingestion.application;

import com.example.docnest.common.ApiException;
import com.example.docnest.common.TenantId;
import com.example.docnest.common.config.AppProperties;
import com.example.docnest.common.web.CorrelationContext;
import com.example.docnest.document.application.IngestionJobSubmitter;
import com.example.docnest.document.domain.DocumentId;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

/**
 * Bounded ingestion queue. Enqueues jobs onto a fixed pool; when the queue is
 * saturated the caller gets a 503 (via {@link IngestionJobSubmitter} contract) and the
 * upload service compensates its reservation.
 */
@Component
public class IngestionQueue implements IngestionJobSubmitter {

	private final TaskExecutor executor;
	private final IngestionWorker worker;

	public IngestionQueue(TaskExecutor ingestionExecutor, IngestionWorker worker) {
		this.executor = ingestionExecutor;
		this.worker = worker;
	}

	@Override
	public void submit(TenantId tenantId, DocumentId documentId) {
		if (!submit(new IngestionJob(tenantId, documentId, CorrelationContext.get(), 0))) {
			throw new ApiException.IngestionQueueFullException();
		}
	}

	/** Recovery submission retains the persisted expected attempt and never compensates storage. */
	public boolean submit(IngestionJob job) {
		try {
			executor.execute(() -> worker.ingest(job));
			return true;
		} catch (TaskRejectedException e) {
			return false;
		}
	}
}