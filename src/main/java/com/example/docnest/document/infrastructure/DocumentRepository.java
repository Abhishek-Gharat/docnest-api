package com.example.docnest.document.infrastructure;

import com.example.docnest.common.TenantId;
import com.example.docnest.document.domain.Document;
import com.example.docnest.document.domain.DocumentId;
import com.example.docnest.document.domain.DocumentStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JDBC repository for tenant-owned documents and their chunks. Every read/update/delete
 * statement carries the tenant predicate; no unscoped lookup exists.
 */
@Repository
public class DocumentRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, tenant_id, title, category, filename, media_type, content_hash,
			       size_bytes, status, error_message, chunk_count, storage_key,
			       ingestion_attempt, created_at, updated_at
			FROM documents
			""";

	private final NamedParameterJdbcTemplate jdbc;

	public DocumentRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Document insert(Document document) {
		jdbc.update("""
				INSERT INTO documents (id, tenant_id, title, category, filename, media_type,
				                       content_hash, size_bytes, status, error_message,
				                       chunk_count, storage_key, ingestion_attempt, created_at, updated_at)
				VALUES (:id, :tenantId, :title, :category, :filename, :mediaType,
				        :contentHash, :sizeBytes, CAST(:status AS document_status), :errorMessage,
				        :chunkCount, :storageKey, :ingestionAttempt, :createdAt, :updatedAt)
				""", params(document));
		return document;
	}

	public Optional<Document> findByTenantAndHash(TenantId tenantId, String contentHash) {
		List<Document> rows = jdbc.query(SELECT_COLUMNS + """
				WHERE tenant_id = :tenantId AND content_hash = :contentHash
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("contentHash", contentHash),
				DocumentRepository::mapRow);
		return rows.stream().findFirst();
	}

	public Optional<Document> findById(TenantId tenantId, DocumentId documentId) {
		List<Document> rows = jdbc.query(SELECT_COLUMNS + """
				WHERE tenant_id = :tenantId AND id = :id
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("id", documentId.value()),
				DocumentRepository::mapRow);
		return rows.stream().findFirst();
	}

	public List<Document> list(TenantId tenantId, int page, int size, SortDirection direction) {
		String order = direction == SortDirection.ASC ? "ASC" : "DESC";
		return jdbc.query(SELECT_COLUMNS + """
				WHERE tenant_id = :tenantId
				ORDER BY created_at %s, id %s
				LIMIT :size OFFSET :offset
				""".formatted(order, order), new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("size", size)
				.addValue("offset", (long) page * size),
				DocumentRepository::mapRow);
	}

	public long count(TenantId tenantId) {
		Long count = jdbc.queryForObject("""
				SELECT COUNT(*) FROM documents WHERE tenant_id = :tenantId
				""", new MapSqlParameterSource("tenantId", tenantId.value()), Long.class);
		return count == null ? 0 : count;
	}

	@Transactional
	public boolean delete(TenantId tenantId, DocumentId documentId) {
		int updated = jdbc.update("""
				DELETE FROM documents WHERE tenant_id = :tenantId AND id = :id
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("id", documentId.value()));
		return updated > 0;
	}

	/**
	 * Claims a PROCESSING document for ingestion by incrementing its attempt counter.
	 * Returns true only if this call won the claim.
	 */
	public boolean claimForIngestion(TenantId tenantId, DocumentId documentId, int expectedAttempt) {
		int updated = jdbc.update("""
				UPDATE documents
				SET ingestion_attempt = ingestion_attempt + 1, updated_at = :now
				WHERE tenant_id = :tenantId AND id = :id
				  AND status = 'PROCESSING' AND ingestion_attempt = :expectedAttempt
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("id", documentId.value())
				.addValue("expectedAttempt", expectedAttempt)
				.addValue("now", OffsetDateTime.now()));
		return updated > 0;
	}

	public boolean markFailed(TenantId tenantId, DocumentId documentId, String reason) {
		int updated = jdbc.update("""
				UPDATE documents
				SET status = 'FAILED', error_message = :reason, updated_at = :now
				WHERE tenant_id = :tenantId AND id = :id AND status = 'PROCESSING'
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("id", documentId.value())
				.addValue("reason", reason)
				.addValue("now", OffsetDateTime.now()));
		return updated > 0;
	}

	/**
	 * Replaces all chunks of a document and updates its chunk count in one transaction.
	 * Status remains PROCESSING until the embedding phase performs the final READY
	 * transition (ADR-002). Existing chunks are deleted first so retries never duplicate.
	 */
	@Transactional
	public void replaceChunks(TenantId tenantId, DocumentId documentId, List<ChunkRow> chunks) {
		jdbc.update("""
				DELETE FROM document_chunks WHERE tenant_id = :tenantId AND document_id = :documentId
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("documentId", documentId.value()));

		if (!chunks.isEmpty()) {
			jdbc.batchUpdate("""
					INSERT INTO document_chunks (id, document_id, tenant_id, chunk_index,
					                             content, page_number, section, token_count, created_at)
					VALUES (:id, :documentId, :tenantId, :chunkIndex,
					        :content, :pageNumber, :section, :tokenCount, :createdAt)
					""", chunks.stream()
					.map(c -> new MapSqlParameterSource()
							.addValue("id", c.id())
							.addValue("documentId", documentId.value())
							.addValue("tenantId", tenantId.value())
							.addValue("chunkIndex", c.chunkIndex())
							.addValue("content", c.content())
							.addValue("pageNumber", c.pageNumber())
							.addValue("section", c.section())
							.addValue("tokenCount", c.tokenCount())
							.addValue("createdAt", OffsetDateTime.now()))
					.toArray(MapSqlParameterSource[]::new));
		}

		jdbc.update("""
				UPDATE documents
				SET chunk_count = :chunkCount, updated_at = :now
				WHERE tenant_id = :tenantId AND id = :id
				""", new MapSqlParameterSource()
				.addValue("tenantId", tenantId.value())
				.addValue("id", documentId.value())
				.addValue("chunkCount", chunks.size())
				.addValue("now", OffsetDateTime.now()));
	}

	/** Atomic tenant-scoped replacement and READY transition. */
	@Transactional
	public boolean finalizeReady(TenantId tenantId, DocumentId documentId, List<EmbeddedChunkRow> chunks) {
		var p = new MapSqlParameterSource().addValue("tenantId", tenantId.value()).addValue("id", documentId.value());
		if (jdbc.query("SELECT id FROM documents WHERE tenant_id=:tenantId AND id=:id AND status='PROCESSING' FOR UPDATE",
				p, (rs, n) -> rs.getObject(1, UUID.class)).isEmpty()) return false;
		jdbc.update("DELETE FROM document_chunks WHERE tenant_id=:tenantId AND document_id=:id", p);
		if (!chunks.isEmpty()) jdbc.batchUpdate("""
				INSERT INTO document_chunks (id,document_id,tenant_id,chunk_index,content,page_number,section,token_count,embedding,created_at)
				VALUES (:chunkId,:documentId,:tenantId,:chunkIndex,:content,:pageNumber,:section,:tokenCount,CAST(:embedding AS vector),:createdAt)
				""", chunks.stream().map(c -> new MapSqlParameterSource()
				.addValue("chunkId", c.id()).addValue("documentId", documentId.value()).addValue("tenantId", tenantId.value())
				.addValue("chunkIndex", c.chunkIndex()).addValue("content", c.content()).addValue("pageNumber", c.pageNumber())
				.addValue("section", c.section()).addValue("tokenCount", c.tokenCount()).addValue("embedding", vectorLiteral(c.embedding()))
				.addValue("createdAt", OffsetDateTime.now())).toArray(MapSqlParameterSource[]::new));
		return jdbc.update("UPDATE documents SET status='READY',chunk_count=:count,error_message=NULL,updated_at=:now WHERE tenant_id=:tenantId AND id=:id AND status='PROCESSING'",
				p.addValue("count", chunks.size()).addValue("now", OffsetDateTime.now())) == 1;
	}

	public List<RecoveryCandidate> findStaleProcessing(OffsetDateTime cutoff, int limit) {
		return jdbc.query("SELECT tenant_id,id,storage_key,ingestion_attempt FROM documents WHERE status='PROCESSING' AND updated_at<:cutoff ORDER BY updated_at,id LIMIT :limit",
				new MapSqlParameterSource().addValue("cutoff", cutoff).addValue("limit", limit),
				(rs, n) -> new RecoveryCandidate(new TenantId(rs.getObject("tenant_id", UUID.class)),
						new DocumentId(rs.getObject("id", UUID.class)), rs.getString("storage_key"), rs.getInt("ingestion_attempt")));
	}

	private static String vectorLiteral(float[] vector) {
		StringBuilder value = new StringBuilder("[");
		for (int i = 0; i < vector.length; i++) { if (i > 0) value.append(','); value.append(Float.toString(vector[i])); }
		return value.append(']').toString();
	}

	public record EmbeddedChunkRow(UUID id, int chunkIndex, String content, Integer pageNumber,
			String section, int tokenCount, float[] embedding) { }

	public record RecoveryCandidate(TenantId tenantId, DocumentId documentId, String storageKey,
			int ingestionAttempt) { }

	public record ChunkRow(UUID id, int chunkIndex, String content, Integer pageNumber,
			String section, int tokenCount) {
	}

	public enum SortDirection {
		ASC, DESC
	}

	private MapSqlParameterSource params(Document document) {
		return new MapSqlParameterSource()
				.addValue("id", document.id().value())
				.addValue("tenantId", document.tenantId().value())
				.addValue("title", document.title())
				.addValue("category", document.category())
				.addValue("filename", document.filename())
				.addValue("mediaType", document.mediaType())
				.addValue("contentHash", document.contentHash())
				.addValue("sizeBytes", document.sizeBytes())
				.addValue("status", document.status().name())
				.addValue("errorMessage", document.errorMessage())
				.addValue("chunkCount", document.chunkCount())
				.addValue("storageKey", document.storageKey())
				.addValue("ingestionAttempt", document.ingestionAttempt())
				.addValue("createdAt", document.createdAt())
				.addValue("updatedAt", document.updatedAt());
	}

	private static Document mapRow(ResultSet rs, int rowNum) throws SQLException {
		return new Document(
				DocumentId.parse(rs.getString("id")),
				TenantId.parse(rs.getString("tenant_id")),
				rs.getString("title"),
				rs.getString("category"),
				rs.getString("filename"),
				rs.getString("media_type"),
				rs.getString("content_hash"),
				rs.getLong("size_bytes"),
				DocumentStatus.valueOf(rs.getString("status")),
				rs.getString("error_message"),
				rs.getInt("chunk_count"),
				rs.getString("storage_key"),
				rs.getInt("ingestion_attempt"),
				rs.getObject("created_at", OffsetDateTime.class),
				rs.getObject("updated_at", OffsetDateTime.class));
	}
}