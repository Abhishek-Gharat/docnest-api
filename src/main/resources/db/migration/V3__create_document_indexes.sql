CREATE INDEX ix_documents_tenant_created
  ON documents (tenant_id, created_at DESC, id DESC);
CREATE INDEX ix_documents_tenant_status
  ON documents (tenant_id, status);
CREATE INDEX ix_chunks_tenant_document
  ON document_chunks (tenant_id, document_id, chunk_index);