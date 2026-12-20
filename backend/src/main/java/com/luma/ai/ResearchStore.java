package com.luma.ai;

import com.luma.auth.AccountProblem;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ResearchStore {
    record Citation(int reference, UUID chunkId, UUID documentId, String label, int page,
                    String excerpt, double similarity) {}
    record ThreadInfo(UUID id, String title, long version, List<UUID> documents) {}
    record Message(UUID id, String role, String text, String task, String outcome,
                   String model, Long elapsedMs, Long retrievalMs, Integer inputTokens, Integer outputTokens,
                   List<Citation> citations) {}
    record History(ThreadInfo conversation, List<Message> messages) {}
    private final JdbcTemplate sql;
    ResearchStore(JdbcTemplate sql) { this.sql=sql; }

    private static String ids(List<UUID> ids) {
        return "{" + String.join(",",ids.stream().map(UUID::toString).toList()) + "}";
    }

    void check(UUID user, List<UUID> docs, UUID model, boolean lock) {
        var states = sql.queryForList("""
                SELECT coalesce(j.state,'QUEUED') FROM documents d LEFT JOIN research_jobs j
                  ON j.document_id=d.id AND j.model_id=?
                WHERE d.user_id=? AND d.id=ANY(?::uuid[]) AND d.status='READY' ORDER BY d.id
                """+(lock?" FOR UPDATE OF d":""),String.class,model,user,ids(docs));
        if(states.size()!=docs.size()) throw missing();
        if(states.stream().anyMatch(s->!s.equals("INDEXED"))) throw conflict("Wait for all selected documents to finish indexing.");
    }

    List<Citation> rank(UUID user, List<UUID> docs, UUID model, float[] vector, boolean overview, int k, double min) {
        // Materialize the owner and vector space before applying distance to a mixed-dimension table.
        return sql.query("""
                WITH eligible AS MATERIALIZED (
                    SELECT c.id,c.document_id,d.display_name,c.page_start,c.content,e.embedding
                    FROM documents d JOIN document_chunks c ON c.document_id=d.id
                    JOIN chunk_embeddings e ON e.chunk_id=c.id
                    WHERE d.user_id=? AND d.id=ANY(?::uuid[]) AND d.status='READY' AND e.model_id=?
                ), scored AS (
                    SELECT *, CASE WHEN ? THEN
                       0.3*(1-(embedding <=> ?::vector)) + 0.7*(1-(embedding <=> avg(embedding) OVER (PARTITION BY document_id)))
                       ELSE 1-(embedding <=> ?::vector) END AS score FROM eligible
                ), ranked AS (
                    SELECT *, row_number() OVER(PARTITION BY document_id ORDER BY score DESC,id) AS position
                    FROM scored WHERE score>=? AND score<='1.000001'::float8
                ) SELECT id,document_id,display_name,page_start,content,score FROM ranked
                  ORDER BY (position=1) DESC,score DESC,id LIMIT ?
                """,(r,i)->new Citation(i+1,r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                r.getString(3),r.getInt(4),r.getString(5),r.getDouble(6)),user,ids(docs),model,overview,
                Arrays.toString(vector),Arrays.toString(vector),min,k);
    }

    private static final String THREADS = """
            SELECT t.id,t.title,t.version,ARRAY(SELECT document_id FROM conversation_documents
                WHERE conversation_id=t.id AND user_id=t.user_id ORDER BY document_id)
            FROM chat_conversations t WHERE t.user_id=?
            """;

    List<ThreadInfo> threads(UUID user, int page) {
        return sql.query(THREADS+" ORDER BY updated_at DESC,id LIMIT 30 OFFSET ?",this::thread,user,page*30);
    }

    private ThreadInfo thread(java.sql.ResultSet r,int index) throws java.sql.SQLException {
        return new ThreadInfo(r.getObject(1,UUID.class),r.getString(2),r.getLong(3),
                List.of((UUID[])r.getArray(4).getArray()));
    }

    ThreadInfo find(UUID user, UUID id) {
        return sql.query(THREADS+" AND id=?",this::thread,user,id).stream().findFirst().orElseThrow(ResearchStore::missing);
    }

    History history(UUID user, UUID id) {
        var thread=find(user,id);
        Map<UUID,List<Citation>> refs=new HashMap<>();
        sql.query("""
                SELECT a.message_id,a.reference,c.id,d.id,d.display_name,c.page_start,
                    left(c.content,a.excerpt_length),a.similarity
                FROM chat_citations a JOIN chat_messages m ON m.id=a.message_id
                JOIN chat_conversations t ON t.id=m.conversation_id
                JOIN document_chunks c ON c.id=a.chunk_id JOIN documents d ON d.id=c.document_id
                JOIN conversation_documents cd ON cd.document_id=d.id AND cd.conversation_id=t.id
                WHERE t.id=? AND t.user_id=? AND d.user_id=t.user_id ORDER BY a.reference
                """,r->{ refs.computeIfAbsent(r.getObject(1,UUID.class),ignored->new ArrayList<>())
                .add(new Citation(r.getInt(2),r.getObject(3,UUID.class),r.getObject(4,UUID.class),
                        r.getString(5),r.getInt(6),r.getString(7),r.getDouble(8))); },id,user);
        var messages=sql.query("""
                SELECT m.id,m.speaker,m.content,m.task,m.outcome,m.model_name,m.elapsed_ms,m.retrieval_ms,
                       m.input_tokens,m.output_tokens
                FROM chat_messages m JOIN chat_conversations t ON t.id=m.conversation_id
                WHERE t.id=? AND t.user_id=? ORDER BY m.ordinal
                """,(r,i)->new Message(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),
                  r.getString(5),r.getString(6),r.getObject(7,Long.class),r.getObject(8,Long.class),
                  r.getObject(9,Integer.class),r.getObject(10,Integer.class),
                  refs.getOrDefault(r.getObject(1,UUID.class),List.of())),id,user);
        return new History(thread,messages);
    }

    void delete(UUID user,UUID id) {
        if(sql.update("DELETE FROM chat_conversations WHERE id=? AND user_id=?",id,user)==0) throw missing();
    }

    @Transactional
    public UUID save(UUID user, List<UUID> docs, UUID model, ThreadInfo previous, String question, Message answer) {
        check(user,docs,model,true);
        UUID id;
        if(previous==null) {
            id=sql.queryForObject("INSERT INTO chat_conversations(user_id,title) VALUES (?,left(?,120)) RETURNING id",
                    UUID.class,user,question);
            for(UUID doc:docs) sql.update("""
                    INSERT INTO conversation_documents(conversation_id,document_id,user_id) VALUES (?,?,?)
                    """,id,doc,user);
        } else {
            id=previous.id();
            if(sql.update("""
                    UPDATE chat_conversations SET title=title WHERE id=? AND user_id=? AND version=?
                    """,id,user,previous.version())==0) throw conflict("Conversation changed. Reload it to continue.");
        }
        int next=sql.queryForObject("SELECT coalesce(max(ordinal),-1)+1 FROM chat_messages WHERE conversation_id=?",
                Integer.class,id);
        sql.update("INSERT INTO chat_messages(conversation_id,speaker,ordinal,content,task) VALUES (?,'USER',?,?,?)",
                id,next,question,answer.task());
        sql.update("""
                INSERT INTO chat_messages(id,conversation_id,speaker,ordinal,content,task,outcome,model_name,
                    elapsed_ms,retrieval_ms,input_tokens,output_tokens) VALUES (?,?,'ASSISTANT',?,?,?,?,?,?,?,?,?)
                """,answer.id(),id,next+1,answer.text(),answer.task(),answer.outcome(),answer.model(),
                answer.elapsedMs(),answer.retrievalMs(),answer.inputTokens(),answer.outputTokens());
        for (Citation c:answer.citations()) sql.update("""
                INSERT INTO chat_citations(message_id,chunk_id,reference,excerpt_length,similarity)
                VALUES (?,?,?,?,?)
                """,answer.id(),c.chunkId(),c.reference(),c.excerpt().codePointCount(0,c.excerpt().length()),c.similarity());
        return id;
    }

    static AccountProblem missing() { return new AccountProblem(HttpStatus.NOT_FOUND,"Research source not found."); }
    static AccountProblem conflict(String text) { return new AccountProblem(HttpStatus.CONFLICT,text); }
}
