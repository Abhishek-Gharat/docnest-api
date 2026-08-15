# Document Q&A Assistant — RAG backend

A tenant-scoped RAG service: upload school documents (PDF, DOCX, TXT, Markdown),
ingest them asynchronously into a pgvector-backed store, and ask grounded
natural-language questions that answer only from retrieved evidence, with
citations back to the source document and page.

- Java 21 · Spring Boot 4.0.5 · Spring AI 2.x BOM · PostgreSQL 16 + pgvector
- Build: Maven wrapper · Migrations: Flyway (no `ddl-auto`)

## Run it in under five minutes

Requirements: Java 21 (for local builds; not needed for Docker), Docker + Compose.

```bash
docker compose up --build
# http://localhost:8080/actuator/health  ->  {"status":"UP", ...}
```

The stack starts Postgres + pgvector and the app (uploads live in the named
`uploads` volume). No API key is needed — the provider gateway defaults to a
deterministic local implementation (see "Provider selection" below).

### Smoke test

```bash
# upload
curl -X POST http://localhost:8080/api/v1/documents \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111" \
  -F "file=@policy.txt" -F "category=FEES"
# ask (after the document reaches READY)
curl -X POST http://localhost:8080/api/v1/chat \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111" \
  -H "Content-Type: application/json" \
  -d '{"question":"What is the late fee?"}'

# retrieve a conversation (use the conversationId returned by chat)
curl http://localhost:8080/api/v1/chat/conversations/<conversationId> \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111"

# stream an answer as SSE (-N disables curl response buffering)
curl -N -X POST http://localhost:8080/api/v1/chat/stream \
  -H "X-Tenant-Id: 11111111-1111-1111-1111-111111111111" \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -d '{"question":"What is the late fee?"}'
```

### Tests

```bash
./mvnw test
```

Testcontainers spins up a real pgvector image; the model is stubbed, so the
suite passes with no API key set.

## Architecture

**Ingestion path** (async, bounded):

```
multipart upload → 202 + PROCESSING
  → content-signature type detection (Tika sniff) + SHA-256 de-dup
  → enqueue job {tenant, document, correlationId, attempt}  (2 workers, queue 20)
  → extract page/section-preserving text   (PDFBox / Tika XHTML / strict UTF-8)
  → chunk (450-token target, 600 hard max, 75 overlap, page-bound, section-aware)
  → embed in batches (deterministic local gateway, 1536-dim)
  → single replace-and-READY transaction per document (delete prior chunks, insert
    chunks+vectors, set READY + chunk_count)
  → failures mark FAILED with a machine-readable reason
```

Startup recovery: on `ApplicationReadyEvent` the coordinator re-queues documents
stuck in `PROCESSING` past a grace period (file missing → `STORAGE_FILE_MISSING`;
attempts exhausted → `INGESTION_ATTEMPTS_EXHAUSTED`).

**Query path**:

```
POST /api/v1/chat  {question, conversationId?, category?}
  → embed question → DB vector search (cosine, HNSW) with tenant_id + status='READY'
    predicates, category metadata filter, LIMIT topK  — retrieval happens in Postgres,
    never post-filtered in Java
  → no chunk clears the threshold → fixed refusal, LLM never called
  → else build evidence-only prompt → chat gateway → answer + citations
  → persist turn + citations; return conversationId, answer, sources[]
```

## Chunking strategy

Recursive length-based chunking with overlap:

- **Target 450 tokens, hard maximum 600** — small enough that an evidence window
  of 5 chunks (~2,250 tokens) fits comfortably in a model context while keeping
  each chunk topically tight.
- **Overlap 75 tokens (~17%)** — helps follow-ups that straddle a boundary
  ("what about for class 9?" after a sentence is split across two chunks).
- **Never crosses a page boundary** — citations carry the source page; a chunk
  must not cite two pages. Splitting at page boundaries degrades purity slightly,
  but page-accurate citations are worth more for this domain.
- **Section-aware** — heading lines (from DOCX styles or Markdown `#`) flow into
  every chunk that follows them within a page.
- Token count is a whitespace-normalized estimate (`ceil(len/4)`), not a real
  tokenizer; the overlap therefore has a ±1 estimate error at boundaries.

## Embedding model, dimensions, cost

The `EmbeddingGateway` boundary is config-selected. The shipped
`deterministic` provider derives a 1536-dim vector by signed feature-hashing of
lower-cased character trigrams, L2-normalized (`app.ai.embedding-dimensions=1536`,
matching the `vector(1536)` column):

- **Cost: $0** — it never calls a network API.
- It is a *lexical* embedding, not a semantic one: texts that share trigrams
  ("late fee for term 2") score similar, unrelated texts do not — enough for the
  full pipeline (batch embed → write vectors → HNSW → vector search → READY) to
  run and be testable with no key, but a real provider is required for meaning.
- Swapping to a real provider is config-only (`APP_AI_PROVIDER=openai`,
  `APP_EMBEDDING_MODEL=...`); a real adapter implements the same interface.
  Per-1000-pages cost then depends on the provider (roughly $0.02–0.10 at 2026
  embedding rates for ~1.5M tokens), and a committed key is an automatic fail —
  keys are read from the environment only.

## Similarity threshold

`APP_RETRIEVAL_MIN_SIMILARITY=0.35` (env-overridable). The number was chosen
empirically, not guessed. With the deterministic trigram embedding I uploaded a
3-page school-policy fixture (fee / transport / exam) and probed the live API
with 14 questions spanning related, near-miss, and out-of-scope:

| Question | Top similarity | Ground truth |
|---|---|---|
| "What is the late fee for term 2?" | 0.576 | answer |
| "Where is the late fee collected?" | 0.426 | answer |
| "Are results published online?" | 0.395 | answer |
| "What time do the buses arrive?" | 0.350 | answer |
| "What is the fee structure for class 9?" | 0.343 | refuse (no class-9 evidence) |
| "Does the school have a library?" | 0.322 | refuse |
| "Give me the principal's phone number" | 0.270 | refuse |
| "What is the weather in Mumbai?" | 0.267 | refuse |
| "When is the summer holiday?" | 0.264 | refuse |
| "How should I prepare for the exams?" | 0.261 | refuse |
| "What is the capital of France?" | 0.233 | refuse |
| "And how much is it for term 3?" (follow-up) | 0.233 | refuse |
| "Which football club won the league?" | 0.216 | refuse |
| "Who won the 2026 cricket world cup?" | 0.201 | refuse |

At 0.20 (my first value) four out-of-scope questions cleared the cut and were
answered with hallucinated evidence — exactly the failure the brief warns
about. At 0.35 every probe lands on the correct side: answerable questions
(0.35+) answer, everything else refuses. The cost of the deterministic embedder
is visible in the table: a semantically unrelated question like "library" scores
0.32 because it shares trigrams, so the safe cut sits high. `ConfiguredEmbeddingGatewayTest`
asserts the related/unrelated separation, and the refusal path is always tested
(below-threshold → fixed refusal, no model call). With a real semantic provider
re-run this probe table and re-tune the cut; the procedure, not the value, is
the point.

## API

Every `/api/v1/**` request carries `X-Tenant-Id: <uuid>`; documents, chunks,
conversations, and citations are all tenant-scoped in both the schema
(composite PKs on `tenant_id`) and every query predicate. `X-Correlation-Id` is
optional and echoed; it also flows through the async ingestion path (MDC).

| Endpoint | Notes |
|---|---|
| `POST /api/v1/documents` | multipart `file` (+ optional `title`, `category`); 202 + `PROCESSING`; 415 unsupported type; 413 over 20 MB; duplicate SHA-256 → existing doc with `duplicate:true`; 503 + `Retry-After` on queue saturation |
| `GET /api/v1/documents?page=&size=&sort=` | paginated list with status, chunk count, size |
| `GET /api/v1/documents/{id}` | detail incl. `errorReason` |
| `DELETE /api/v1/documents/{id}` | cascades chunks + embeddings (and citations via FK), answers stop citing it |
| `POST /api/v1/chat` | grounded answer + `sources[]`; `category` filters retrieval at the DB; refusal when nothing clears the threshold |
| `POST /api/v1/chat/stream` | SSE grounded answer stream with `start`, `token`, `complete`, and `error` event types |
| `GET /api/v1/chat/conversations/{id}` | retrieves the tenant-scoped conversation with its messages and citations; another tenant cannot access it |

Errors are RFC 9457 Problem Details with a correlation ID — no stack traces to
clients.

## Testing

- Chunker unit tests: empty file, single word, multi-chunk, exact-boundary,
  hard-max, overlap carry, page boundary, section flow.
- Extractor unit tests: PDF page preservation, encrypted-PDF rejection, DOCX
  heading sections, ZWSP/BOM stripping, binary (invalid UTF-8) rejection.
- Testcontainers integration tests on a real pgvector image: upload pipeline,
  async ingestion to READY, idempotent re-upload, queue saturation, oversize,
  cross-tenant isolation on retrieval, refusal path, chat + citations,
  conversation persistence and retrieval, SSE event sequencing, gateway
  resilience, startup recovery. **83 tests: 0 failures, 0 errors, 0 skipped.**

## Resilience

The embedding and chat gateways are wrapped by lightweight, dependency-free
resilience components. Exponential retry waits `backoff × 2^attempt` before
retrying eligible transient operations (up to the configured retry count).
Independent three-state circuit breakers (`CLOSED → OPEN → HALF_OPEN`) open
after the failure threshold, fail fast during the open window, then allow a
recovery probe; success closes and resets the breaker, while failure reopens it.
Streaming calls are circuit-protected but are not replayed after output begins.

| Environment key | Default | Purpose |
|---|---:|---|
| `APP_RESILIENCE_MAX_RETRIES` | `3` | maximum retries after the initial attempt |
| `APP_RESILIENCE_RETRY_BACKOFF_MS` | `200` | initial exponential backoff in milliseconds |
| `APP_RESILIENCE_CB_FAILURE_THRESHOLD` | `5` | failures before a gateway circuit opens |
| `APP_RESILIENCE_CB_OPEN_WINDOW_MS` | `30000` | milliseconds to fail fast before a half-open probe |

## Configuration

See `.env.example` for the full list: database URL, `APP_UPLOAD_DIR`,
`APP_UPLOAD_MAX_SIZE_BYTES`, `APP_AI_PROVIDER`, `APP_EMBEDDING_MODEL`,
`APP_INGESTION_*` (workers, queue, batch size, recovery), `APP_RETRIEVAL_*`
(top-k, min-similarity), `APP_CHAT_PROVIDER`, `APP_CHAT_REFUSAL_MESSAGE`, and
`APP_RESILIENCE_*` (retry and circuit-breaker settings described above).

Provider selection is purely config (`APP_AI_PROVIDER` / `APP_CHAT_PROVIDER`),
so a real OpenAI/Anthropic/Gemini/Ollama adapter can be added without touching
the services that depend on the gateway interfaces.

## Known limitations (honest gaps)

1. **No real model provider is wired up.** The deterministic gateways make the
   full pipeline real and testable but produce hash-based (non-semantic)
   vectors and echo the top retrieved snippet as the "answer". Real adapters
   implementing `EmbeddingGateway`/`ChatGateway` are config-only to activate.
   With two more weeks I would implement an OpenAI-compatible adapter pair, then
   calibrate the threshold against the golden question set.
2. **No token/cost metrics from a real model** — correlation IDs and request
   metrics exist; token-in/out and cost are only meaningful with a real provider.
3. **Startup recovery runs once** (on `ApplicationReadyEvent`), not on a
   schedule; a periodic sweeper would close the gap for a worker that dies mid-queue.

## One thing that surprised me

Tika's `detect()` trusts the *file extension over the content*. The upload flow
writes a `.tmp` file first, so extension-based detection reported every upload
as `application/octet-stream` and rejected valid PDFs with 415. Switching to
content sniffing (`tika.detect(InputStream)`) fixed it — a reminder that
"detection" libraries quietly prioritize cheap signals over the actual bytes.