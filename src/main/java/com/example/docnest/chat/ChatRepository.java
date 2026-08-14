package com.example.docnest.chat;

import com.example.docnest.common.TenantId;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class ChatRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ChatRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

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
        var base=new MapSqlParameterSource().addValue("tenant",tenant.value()).addValue("conversation",conversation)
                .addValue("category",category).addValue("now",now);
        jdbc.update("INSERT INTO conversations(id,tenant_id,category,created_at,updated_at) VALUES(:conversation,:tenant,:category,:now,:now) ON CONFLICT(tenant_id,id) DO UPDATE SET updated_at=:now",base);
        UUID user=UUID.randomUUID(), assistant=UUID.randomUUID();
        jdbc.update("INSERT INTO conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) VALUES(:id,:conversation,:tenant,'USER',:content,false,:now)", new MapSqlParameterSource(base.getValues()).addValue("id",user).addValue("content",question));
        jdbc.update("INSERT INTO conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) VALUES(:id,:conversation,:tenant,'ASSISTANT',:content,:refused,:now)", new MapSqlParameterSource(base.getValues()).addValue("id",assistant).addValue("content",answer).addValue("refused",refused));
        int rank=0;
        for (RetrievedChunk c: chunks) jdbc.update("INSERT INTO message_citations(id,tenant_id,message_id,document_id,chunk_id,rank,similarity,excerpt,page_number,section,created_at) VALUES(:id,:tenant,:message,:document,:chunk,:rank,:similarity,:excerpt,:page,:section,:now)",
                new MapSqlParameterSource().addValue("id",UUID.randomUUID()).addValue("tenant",tenant.value()).addValue("message",assistant).addValue("document",c.documentId()).addValue("chunk",c.chunkId()).addValue("rank",++rank).addValue("similarity",c.similarity()).addValue("excerpt",excerpt(c.content())).addValue("page",c.pageNumber()).addValue("section",c.section()).addValue("now",now));
        return assistant;
    }

    static String excerpt(String s) { String clean=PromptSafety.clean(s); return clean.length()<=300?clean:clean.substring(0,300); }
    private static String vectorLiteral(float[] v) { StringBuilder s=new StringBuilder("["); for(int i=0;i<v.length;i++){if(i>0)s.append(',');s.append(v[i]);} return s.append(']').toString(); }
}
 
