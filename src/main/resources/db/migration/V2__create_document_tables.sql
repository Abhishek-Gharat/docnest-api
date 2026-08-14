CREATE TYPE document_status AS ENUM ('PROCESSING', 'READY', 'FAILED');

CREATE TABLE documents (
  id uuid PRIMARY KEY,
  tenant_id uuid NOT NULL,
  title varchar(300) NOT NULL,
  category varchar(50),
  filename varchar(255) NOT NULL,
  media_type varchar(100) NOT NULL,
  content_hash char(64) NOT NULL,
  size_bytes bigint NOT NULL CHECK (size_bytes BETWEEN 0 AND 20971520),
  status document_status NOT NULL,
  error_message varchar(1000),
  chunk_count integer NOT NULL DEFAULT 0 CHECK (chunk_count >= 0),
  storage_key varchar(500) NOT NULL,
  ingestion_attempt integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  CONSTRAINT uq_documents_tenant_hash UNIQUE (tenant_id, content_hash),
  CONSTRAINT uq_documents_id_tenant UNIQUE (id, tenant_id),
  CONSTRAINT ck_document_error_state CHECK (
    (status = 'FAILED' AND error_message IS NOT NULL) OR
    (status <> 'FAILED' AND error_message IS NULL)
  )
);

-- embedding is intentionally nullable in this phase: chunks are persisted before
-- vectors exist. A later migration tightens the column to NOT NULL when the first
-- embeddings are stored (see ADR-002).
CREATE TABLE document_chunks (
  id uuid PRIMARY KEY,
  document_id uuid NOT NULL,
  tenant_id uuid NOT NULL,
  chunk_index integer NOT NULL CHECK (chunk_index >= 0),
  content text NOT NULL CHECK (length(btrim(content)) > 0),
  page_number integer CHECK (page_number > 0),
  section varchar(500),
  token_count integer NOT NULL CHECK (token_count > 0),
  embedding vector(1536),
  created_at timestamptz NOT NULL,
  CONSTRAINT fk_chunk_document_tenant
    FOREIGN KEY (document_id, tenant_id)
    REFERENCES documents(id, tenant_id) ON DELETE CASCADE,
  CONSTRAINT uq_chunk_order UNIQUE (document_id, chunk_index)
);