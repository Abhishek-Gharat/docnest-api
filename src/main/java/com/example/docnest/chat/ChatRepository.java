package com.example.docnest.chat;

import com.example.docnest.common.TenantId;
import com.example.docnest.ingestion.chunk.TokenEstimator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Repository
public class ChatRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ChatRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Turn(String role, String content) { }

    /**
     * Loads the most recent turns of a conversation (newest-first capped by maxTurns,
     * then trimmed oldest-first to the token budget). Chronological order is returned.
     * Tenant-scoped: an absent or foreign conversation yields an empty list.
     */
    public List<Turn> loadRecentTurns(TenantId tenant, UUID conversationId, int maxTurns, int tokenBudget) {
        List<Turn> turns = new ArrayList<>(jdbc.query(
            "SELECT role, content FROM conversation_messages WHERE tenant_id=:tenant AND conversation_id=:id" +
            " ORDER BY created_at DESC, id DESC LIMIT :limit",
            new MapSqlParameterSource().addValue("tenant", tenant.value()).addValue("id", conversationId)
                .addValue("limit", Math.max(0, maxTurns) * 2L),
            (rs, n) -> new Turn(rs.getString("role"), rs.getString("content"))));
        List<Turn> kept = new ArrayList<>(turns.size());
        int used = 0;
        for (Turn turn : turns) {
            int estimate = TokenEstimator.estimate(turn.content());
            if (used + estimate > tokenBudget) continue;
            kept.add(turn);
            used += estimate;
        }
        Collections.reverse(kept);
        return kept;
    }

    public List<RetrievedChunk> retrieve(TenantId tenant, String category, float[] embedding, int topK, double minimum) {
        String vector = vectorLiteral(embedding);
        return jdbc.query("""
            SELECT c.id chunk_id,c.document_id,d.title,d.category,c.content,c.page_number,c.section,
                   1-(c.embedding <=> CAST(:embedding AS vector)) similarity
            FROM document_chunks c JOIN documents d ON d.id=c.document_id AND d.tenant_id=c.tenant_id
            WHERE c.tenant_id=:tenant AND d.status='READY' AND c.embedding IS NOT NULL
              AND (CAST(:category AS varchar) IS NULL OR d.category=CAST(:category AS varchar))
              AND 1-(c.embedding <=> CAST(:embedding AS vector)) >= :minimum
            ORDER BY c.embedding <=> CAST(:embedding AS vector), d.id, c.chunk_index, c.id LIMIT :topK
            """, new MapSqlParameterSource().addValue("tenant", tenant.value()).addValue("category", category)
                .addValue("embedding", vector).addValue("minimum", minimum).addValue("topK", topK),
            (rs,n) -> new RetrievedChunk(rs.getObject("chunk_id",UUID.class),rs.getObject("document_id",UUID.class),
                rs.getString("title"),rs.getString("category"),rs.getString("content"),
                (Integer)rs.getObject("page_number"),rs.getString("section"),rs.getDouble("similarity")));
    }

    @Transactional
    public UUID persist(TenantId tenant, UUID conversation, String category, String question,
                        String answer, boolean refused, List<RetrievedChunk> chunks) {
        OffsetDateTime now=OffsetDateTime.now();
        OffsetDateTime assistantNow=now.plusNanos(1_000);
        var base=new MapSqlParameterSource().addValue("tenant",tenant.value()).addValue("conversation",conversation)
                .addValue("category",category).addValue("now",now).addValue("assistantNow",assistantNow);
        jdbc.update("INSERT INTO conversations(id,tenant_id,category,created_at,updated_at) VALUES(:conversation,:tenant,:category,:now,:now) ON CONFLICT(tenant_id,id) DO UPDATE SET updated_at=:now",base);
        UUID user=UUID.randomUUID(), assistant=UUID.randomUUID();
        jdbc.update("INSERT INTO conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) VALUES(:id,:conversation,:tenant,'USER',:content,false,:now)", new MapSqlParameterSource(base.getValues()).addValue("id",user).addValue("content",question));
        jdbc.update("INSERT INTO conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) VALUES(:id,:conversation,:tenant,'ASSISTANT',:content,:refused,:assistantNow)", new MapSqlParameterSource(base.getValues()).addValue("id",assistant).addValue("content",answer).addValue("refused",refused));
        int rank=0;
        for (RetrievedChunk c: chunks) jdbc.update("INSERT INTO message_citations(id,tenant_id,message_id,document_id,chunk_id,rank,similarity,excerpt,page_number,section,created_at) VALUES(:id,:tenant,:message,:document,:chunk,:rank,:similarity,:excerpt,:page,:section,:now)",
                new MapSqlParameterSource().addValue("id",UUID.randomUUID()).addValue("tenant",tenant.value()).addValue("message",assistant).addValue("document",c.documentId()).addValue("chunk",c.chunkId()).addValue("rank",++rank).addValue("similarity",c.similarity()).addValue("excerpt",excerpt(c.content())).addValue("page",c.pageNumber()).addValue("section",c.section()).addValue("now",now));
        return assistant;
    }

    public ConversationResponse findConversation(TenantId tenant, UUID conversationId) {
        // 1. Load conversation header
        var rows = jdbc.query(
            "SELECT id, category, created_at, updated_at FROM conversations WHERE tenant_id=:tenant AND id=:id",
            new MapSqlParameterSource().addValue("tenant", tenant.value()).addValue("id", conversationId),
            (rs, n) -> new Object[]{
                rs.getObject("id", UUID.class),
                rs.getString("category"),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
            });
        if (rows.isEmpty()) return null;
        Object[] header = rows.getFirst();
        String category = (String) header[1];
        String createdAt = header[2].toString();
        String updatedAt = header[3].toString();

        // 2. Load messages
        var messages = jdbc.query(
            "SELECT id, role, content, refused, created_at FROM conversation_messages WHERE tenant_id=:tenant AND conversation_id=:id ORDER BY created_at, id",
            new MapSqlParameterSource().addValue("tenant", tenant.value()).addValue("id", conversationId),
            (rs, n) -> new Object[]{
                rs.getObject("id", UUID.class),
                rs.getString("role"),
                rs.getString("content"),
                rs.getBoolean("refused"),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
            });

        // 3. Load citations for ASSISTANT messages
        var messageResponses = new java.util.ArrayList<ConversationResponse.MessageResponse>();
        for (Object[] msg : messages) {
            UUID msgId = (UUID) msg[0];
            String role = (String) msg[1];
            String content = (String) msg[2];
            boolean refused = (boolean) msg[3];
            String msgCreatedAt = msg[4].toString();

            List<CitationResponse> citations = List.of();
            if ("ASSISTANT".equals(role)) {
                citations = jdbc.query(
                    "SELECT mc.document_id, d.title, mc.page_number, mc.section, mc.similarity, mc.excerpt " +
                    "FROM message_citations mc JOIN documents d ON d.id=mc.document_id " +
                    "WHERE mc.tenant_id=:tenant AND mc.message_id=:msgId ORDER BY mc.rank",
                    new MapSqlParameterSource().addValue("tenant", tenant.value()).addValue("msgId", msgId),
                    (rs, n) -> new CitationResponse(
                        rs.getObject("document_id", UUID.class).toString(),
                        rs.getString("title"),
                        (Integer) rs.getObject("page_number"),
                        rs.getString("section"),
                        rs.getDouble("similarity"),
                        rs.getString("excerpt")
                    ));
            }
            messageResponses.add(new ConversationResponse.MessageResponse(
                msgId.toString(), role, content, refused, msgCreatedAt, citations));
        }

        return new ConversationResponse(conversationId.toString(), category, createdAt, updatedAt, messageResponses);
    }

    static String excerpt(String s) { String clean=PromptSafety.clean(s); return clean.length()<=300?clean:clean.substring(0,300); }
    private static String vectorLiteral(float[] v) { StringBuilder s=new StringBuilder("["); for(int i=0;i<v.length;i++){if(i>0)s.append(',');s.append(v[i]);} return s.append(']').toString(); }
}
 
