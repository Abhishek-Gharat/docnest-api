package com.example.docnest.chat;

import com.example.docnest.AbstractIntegrationTest;
import com.example.docnest.common.TenantId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRepositoryIntegrationTest extends AbstractIntegrationTest {
    @Autowired ChatRepository repository;
    @Autowired JdbcTemplate jdbc;

    @Test
    void retrievalIsTenantReadyCategoryThresholdTopKAndStableOrdered() {
        TenantId tenant = new TenantId(UUID.fromString(tenantId));
        TenantId other = new TenantId(UUID.randomUUID());
        float[] query = vector(1, 0);
        UUID first = document(tenant, "First", "policy", "READY");
        UUID second = document(tenant, "Second", "policy", "READY");
        UUID wrongCategory = document(tenant, "Wrong category", "finance", "READY");
        UUID processing = document(tenant, "Processing", "policy", "PROCESSING");
        UUID foreign = document(other, "Foreign secret", "policy", "READY");
        chunk(first, 0, "first-0", vector(1, 0));
        chunk(first, 1, "first-1", vector(1, 0));
        chunk(second, 0, "second", vector(.8f, .6f));
        chunk(wrongCategory, 0, "finance", vector(1, 0));
        chunk(processing, 0, "not-ready", vector(1, 0));
        chunk(foreign, 0, "foreign", vector(1, 0));

        List<RetrievedChunk> result = repository.retrieve(tenant, "policy", query, 2, .75);

        assertThat(result).extracting(RetrievedChunk::content).containsExactly("first-0", "first-1");
        assertThat(repository.retrieve(tenant, "policy", query, 10, .9))
                .extracting(RetrievedChunk::content).containsExactly("first-0", "first-1");
        assertThat(repository.retrieve(tenant, "finance", query, 10, .9))
                .extracting(RetrievedChunk::content).containsExactly("finance");
        assertThat(repository.retrieve(other, "policy", query, 10, .9))
                .extracting(RetrievedChunk::content).containsExactly("foreign");
    }

    @Test
    void persistenceIsTenantScopedAndStoresCitations() {
        TenantId tenant = new TenantId(UUID.fromString(tenantId));
        TenantId other = new TenantId(UUID.randomUUID());
        UUID document = document(tenant, "Policy", "policy", "READY");
        UUID chunk = chunk(document, 0, "Grounded evidence", vector(1, 0));
        RetrievedChunk evidence = new RetrievedChunk(chunk, document, "Policy", "policy",
                "Grounded evidence", 1, "Intro", .98);
        UUID conversation = UUID.randomUUID();

        UUID message = repository.persist(tenant, conversation, "policy", "Question?", "Answer.", false, List.of(evidence));

        assertThat(jdbc.queryForObject("select count(*) from conversations where tenant_id=? and id=?", Integer.class,
                tenant.value(), conversation)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from conversations where tenant_id=? and id=?", Integer.class,
                other.value(), conversation)).isZero();
        var messages = jdbc.queryForList("select role,content,created_at from conversation_messages where tenant_id=? and conversation_id=? order by created_at,id",
                tenant.value(), conversation);
        assertThat(messages).extracting(row -> row.get("role")).containsExactly("USER", "ASSISTANT");
        assertThat(jdbc.queryForObject("""
                select max(created_at) filter (where role='ASSISTANT')
                     > max(created_at) filter (where role='USER')
                from conversation_messages where tenant_id=? and conversation_id=?
                """, Boolean.class, tenant.value(), conversation)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from message_citations where tenant_id=? and message_id=? and document_id=? and chunk_id=?",
                Integer.class, tenant.value(), message, document, chunk)).isEqualTo(1);
    }

    @Test
    void recentTurnsAreChronologicalCappedAndTenantScoped() {
        TenantId tenant = new TenantId(UUID.fromString(tenantId));
        TenantId other = new TenantId(UUID.randomUUID());
        UUID conversation = conversation(tenant, UUID.randomUUID());
        for (int i = 1; i <= 5; i++) {
            jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                    UUID.randomUUID(), conversation, tenant.value(), "USER", "question-" + i, false,
                    Timestamp.from(Instant.now().plusSeconds(i)));
            jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                    UUID.randomUUID(), conversation, tenant.value(), "ASSISTANT", "answer-" + i, false,
                    Timestamp.from(Instant.now().plusSeconds(i + 1)));
        }
        UUID foreign = UUID.randomUUID();
        conversation(other, foreign);
        jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), foreign, other.value(), "USER", "foreign-question", false, Timestamp.from(Instant.now()));

        List<ChatRepository.Turn> turns = repository.loadRecentTurns(tenant, conversation, 3, 10_000);

        assertThat(turns).extracting(ChatRepository.Turn::content)
                .containsExactly("question-3", "answer-3", "question-4", "answer-4", "question-5", "answer-5");
        assertThat(repository.loadRecentTurns(tenant, foreign, 3, 10_000)).isEmpty();
        assertThat(repository.loadRecentTurns(other, foreign, 3, 10_000))
                .extracting(ChatRepository.Turn::content).containsExactly("foreign-question");
    }

    @Test
    void recentTurnsAreTrimmedOldestFirstToTheTokenBudget() {
        TenantId tenant = new TenantId(UUID.fromString(tenantId));
        UUID conversation = conversation(tenant, UUID.randomUUID());
        jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), conversation, tenant.value(), "USER", "old question text", false, Timestamp.from(Instant.now()));
        jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), conversation, tenant.value(), "ASSISTANT", "old answer text", false, Timestamp.from(Instant.now().plusSeconds(1)));
        jdbc.update("insert into conversation_messages(id,conversation_id,tenant_id,role,content,refused,created_at) values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), conversation, tenant.value(), "USER", "new question text", false, Timestamp.from(Instant.now().plusSeconds(2)));

        List<ChatRepository.Turn> turns = repository.loadRecentTurns(tenant, conversation, 6, 8);

        assertThat(turns).extracting(ChatRepository.Turn::content).containsExactly("new question text");
    }

    private UUID conversation(TenantId tenant, UUID id) {
        jdbc.update("insert into conversations(id,tenant_id,category,created_at,updated_at) values(?,?,?,?,?)",
                id, tenant.value(), "policy", Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
        return id;
    }

    private UUID document(TenantId tenant, String title, String category, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into documents(id,tenant_id,title,category,filename,media_type,content_hash,size_bytes,status,error_message,chunk_count,storage_key,created_at,updated_at) values(?,?,?,?,?,?,?,?,?::document_status,null,0,?,?,?)",
                id, tenant.value(), title, category, id + ".txt", "text/plain", hex(id), 1L, status, id.toString(), Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
        return id;
    }

    private UUID chunk(UUID document, int index, String content, float[] embedding) {
        UUID id = UUID.randomUUID();
        UUID tenant = jdbc.queryForObject("select tenant_id from documents where id=?", UUID.class, document);
        jdbc.update("insert into document_chunks(id,document_id,tenant_id,chunk_index,content,page_number,section,token_count,embedding,created_at) values(?,?,?,?,?,?,?,1,?::vector,?)",
                id, document, tenant, index, content, index + 1, "section", literal(embedding), Timestamp.from(Instant.now()));
        return id;
    }

    private static float[] vector(float first, float second) {
        float[] value = new float[1536]; value[0] = first; value[1] = second; return value;
    }

    private static String literal(float[] value) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < value.length; i++) { if (i > 0) out.append(','); out.append(value[i]); }
        return out.append(']').toString();
    }

    private static String hex(UUID id) {
        return id.toString().replace("-", "") + id.toString().replace("-", "");
    }
}
