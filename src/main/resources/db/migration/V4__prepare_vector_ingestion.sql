-- Nullable Phase 2 staging rows remain upgrade-safe. Recovery replaces them with vectors.
CREATE INDEX ix_chunks_embedding_hnsw
  ON document_chunks USING hnsw (embedding vector_cosine_ops)
  WITH (m = 16, ef_construction = 64)
  WHERE embedding IS NOT NULL;
