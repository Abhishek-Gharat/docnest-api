CREATE TABLE conversations (
  id uuid NOT NULL,
  tenant_id uuid NOT NULL,
  category varchar(50),
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  PRIMARY KEY (tenant_id, id)
);

CREATE TABLE conversation_messages (
  id uuid NOT NULL,
  conversation_id uuid NOT NULL,
  tenant_id uuid NOT NULL,
  role varchar(20) NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
  content text NOT NULL CHECK (length(btrim(content)) > 0),
  refused boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL,
  PRIMARY KEY (tenant_id, id),
  FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE message_citations (
  id uuid NOT NULL,
  tenant_id uuid NOT NULL,
  message_id uuid NOT NULL,
  document_id uuid NOT NULL,
  chunk_id uuid NOT NULL,
  rank integer NOT NULL CHECK (rank > 0),
  similarity double precision NOT NULL CHECK (similarity BETWEEN 0 AND 1),
  excerpt text NOT NULL,
  page_number integer,
  section varchar(500),
  created_at timestamptz NOT NULL,
  PRIMARY KEY (tenant_id, id),
  FOREIGN KEY (tenant_id, message_id) REFERENCES conversation_messages(tenant_id, id) ON DELETE CASCADE,
  FOREIGN KEY (document_id, tenant_id) REFERENCES documents(id, tenant_id) ON DELETE CASCADE
);

CREATE INDEX ix_conversations_tenant_updated ON conversations(tenant_id, updated_at DESC, id);
CREATE INDEX ix_messages_tenant_conversation ON conversation_messages(tenant_id, conversation_id, created_at, id);
CREATE INDEX ix_citations_tenant_message ON message_citations(tenant_id, message_id, rank, id);
