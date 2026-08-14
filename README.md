# Document Q&A Assistant — Phase 2: Uploads, Documents & Ingestion

## Requirements

- Java 21 (for local `./mvnw` builds; not needed for Docker)
- Docker and Docker Compose

## Clean-clone startup

```bash
docker compose up --build
```

The application starts on `http://localhost:8080`. Uploaded files are stored in the
named `uploads` volume (inside the container at `/data/uploads`).

## Health

```bash
curl http://localhost:8080/actuator/health
```

Expected response shows `UP` with database component healthy.

## Run tests

```bash
./mvnw test
```

Tests use Testcontainers with a real PostgreSQL + pgvector image. No API key is required.

## API (Phase 2)

Every `/api/v1/**` request must carry the tenant header:

```text
X-Tenant-Id: <UUID>
```

A `X-Correlation-Id` header is optional; one is generated and echoed in every response.

### Upload a document

```bash
curl -X POST http://localhost:8080/api/v1/documents \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111" \
  -F "file=@policy.pdf" \
  -F "title=Fee Policy" \
  -F "category=FEES"
```

- `file` is required; `title` and `category` (pattern `[A-Z][A-Z0-9_-]*`) are optional.
- Supported types: PDF, DOCX, TXT, Markdown — detected from content, cross-checked
  against the declared MIME type and file extension.
- Returns `202 Accepted` with the document; status `PROCESSING` means ingestion is
  running in the background (chunking completes asynchronously).
- Re-uploading identical bytes in the same tenant returns the existing document with
  `duplicate: true`; no duplicate chunks are created.
- Queue saturation returns `503` with `Retry-After: 30`; nothing is persisted.

### List, detail, delete

```bash
curl "http://localhost:8080/api/v1/documents?page=0&size=10&sort=desc" \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111"
curl http://localhost:8080/api/v1/documents/{id} -H "X-Tenant-Id: ..."
curl -X DELETE http://localhost:8080/api/v1/documents/{id} -H "X-Tenant-Id: ..."
```

Detail includes `status`, `chunkCount`, `errorReason` (when failed), and timestamps.

## Current scope

Phase 2 builds on the Phase 1 foundation:

- Spring Boot 4.0.5 on Java 21
- Spring MVC + JDBC + Flyway; PostgreSQL 16 with pgvector (`pgvector/pgvector:0.8.6-pg16`)
- Tenant-scoped documents: upload, list (paginated/sorted), detail, delete — every
  statement carries the tenant predicate
- Content-signature type detection (Apache Tika 3.3.2) with declared-MIME cross-checks
- Page-preserving PDF extraction (PDFBox 3.0.8), DOCX paragraphs with nearest-heading
  sections (Tika XHTML walk), strict UTF-8 TXT/Markdown extraction with binary rejection
- Deterministic chunking: 450-token target, 600 hard maximum, 75-token overlap, pages
  never crossed, sections flow into chunks
- Bounded asynchronous ingestion (2 workers, queue capacity 20); documents end at
  `PROCESSING` with persisted chunks — never `READY` (see ADR-002 in
  `docs/PHASE_02_UPLOAD_AND_DOCUMENTS.md`); failures record a machine-readable reason
- RFC 9457 Problem Details for errors with `X-Correlation-Id` support

## Intentionally not implemented

Embeddings, vector search, retrieval, chat, conversations, streaming, and provider
adapters are Phase 3+. The `embedding vector(1536)` column exists but stays null and is
not indexed until then.

## Known limitations

- Spring Boot 4.0.5 is pinned to a stable 4.0.x release compatible with Spring AI 2.0.x.
- Spring AI 2.0.0 BOM is imported for dependency management, but no provider-specific
  starters or runtime AI integration exist yet.
- Chunk boundaries are heuristic (token estimate, not a real tokenizer); the overlap
  only applies within a page.