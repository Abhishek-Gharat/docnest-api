# Document Q&A Assistant — Phase 1 Foundation

## Requirements

- Java 21 (for local `./mvnw` builds; not needed for Docker)
- Docker and Docker Compose

## Clean-clone startup

```bash
docker compose up --build
```

The application starts on `http://localhost:8080`.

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

## Current scope

Phase 1 proves the stack starts cleanly:

- Spring Boot 4.1.0-RC1 on Java 21
- Spring MVC + JDBC + Flyway
- Spring AI 2.0.0 BOM imported; dependency management is prepared, but no provider integration exists yet
- PostgreSQL 16 with pgvector via pinned version tag `pgvector/pgvector:0.8.6-pg16`
- Docker Compose builds and starts both services
- Actuator health reports database status
- Flyway owns schema (`V1__enable_vector.sql` enables the `vector` extension)
- Integration test verifies Spring context, migration, and extension

## Intentionally not implemented

No document upload, ingestion, embeddings, retrieval, chat, conversations, streaming, or provider adapters in this phase.

## Known limitations

- Spring Boot 4.1.0-RC1 is the latest published version in the public Spring milestone repository. No stable 4.0.x release is publicly available as of project creation. The assignment requires Spring Boot 4.x; RC1 satisfies that constraint.
- Spring AI 2.0.0 BOM is imported for dependency management, but no provider-specific starters or runtime AI integration exist yet.
