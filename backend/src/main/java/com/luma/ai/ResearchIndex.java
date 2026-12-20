package com.luma.ai;

import com.luma.auth.AccountProblem;
import com.luma.documents.EmbeddingSettings;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class ResearchIndex {
    record Source(UUID id, String label, String state, int chunks, int indexed) {}
    private record Job(UUID id, UUID owner, UUID document, UUID lease, int attempt) {}
    private record Input(UUID chunk, String text) {}

    private final JdbcTemplate sql;
    private final TransactionTemplate tx;
    private final AiModels models;
    private final ResearchSettings config;
    private final EmbeddingSettings vector;
    private final UsageLedger ledger;

    ResearchIndex(JdbcTemplate sql, TransactionTemplate tx, AiModels models, ResearchSettings config,
                  EmbeddingSettings vector, UsageLedger ledger) {
        this.sql=sql;
        this.tx=tx;
        this.models=models;
        this.config=config;
        this.vector=vector;
        this.ledger=ledger;
    }

    UUID model() {
        if (!config.enabled()) throw new AccountProblem(HttpStatus.SERVICE_UNAVAILABLE,"AI is not configured.");
        sql.update("""
                INSERT INTO embedding_models(model_key,dimensions) VALUES (?,?) ON CONFLICT DO NOTHING
                """,vector.model(),vector.dimensions());
        return sql.queryForList("SELECT id FROM embedding_models WHERE model_key=? AND dimensions=?",
                UUID.class,vector.model(),vector.dimensions()).stream().findFirst().orElseThrow(() ->
                new AccountProblem(HttpStatus.SERVICE_UNAVAILABLE,"Use a new model key for changed dimensions."));
    }

    List<Source> sources(UUID owner) {
        UUID model = model();
        return sql.query("""
                SELECT d.id,d.display_name,coalesce(j.state,'QUEUED'),count(c.id),count(e.id)
                FROM documents d JOIN document_chunks c ON c.document_id=d.id
                LEFT JOIN research_jobs j ON j.document_id=d.id AND j.model_id=?
                LEFT JOIN chunk_embeddings e ON e.chunk_id=c.id AND e.model_id=?
                WHERE d.user_id=? AND d.status='READY' GROUP BY d.id,j.state ORDER BY d.created_at DESC,d.id
                """,(r,i)->new Source(r.getObject(1,UUID.class),r.getString(2),r.getString(3),
                r.getInt(4),r.getInt(5)),model,model,owner);
    }

    @org.springframework.transaction.annotation.Transactional
    public void retry(UUID owner, UUID doc) {
        UUID active = model();
        if (com.luma.common.WorkCapacity.indexSlots(sql,active)==0) throw com.luma.common.WorkCapacity.full();
        int n=sql.update("""
                UPDATE research_jobs j SET state='QUEUED',attempts=0,available_at=now(),lease=NULL
                FROM documents d WHERE j.document_id=d.id AND j.model_id=? AND d.id=? AND d.user_id=?
                    AND j.state='FAILED'
                """,active,doc,owner);
        if(n!=1) throw new AccountProblem(HttpStatus.NOT_FOUND,"No failed index found.");
    }

    void tick() {
        UUID model = model();
        tx.executeWithoutResult(status -> {
            int slots = com.luma.common.WorkCapacity.indexSlots(sql,model);
            if (slots == 0) return;
            sql.update("""
                INSERT INTO research_jobs(document_id,model_id)
                SELECT d.id,? FROM documents d WHERE d.status='READY'
                   AND EXISTS (SELECT 1 FROM document_chunks WHERE document_id=d.id)
                   AND NOT EXISTS (SELECT 1 FROM research_jobs WHERE document_id=d.id AND model_id=?)
                ORDER BY d.created_at,d.id LIMIT ? ON CONFLICT DO NOTHING
                """,model,model,Math.min(100,slots));
        });
        var jobs = sql.query("""
                UPDATE research_jobs j SET state='INDEXING',lease=gen_random_uuid(),
                    available_at=now()+interval '6 minutes',attempts=j.attempts+1
                FROM documents d WHERE d.id=j.document_id AND j.id=(
                    SELECT id FROM research_jobs WHERE model_id=? AND state IN ('QUEUED','INDEXING','LIMITED')
                        AND available_at<=now() ORDER BY available_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING j.id,d.user_id,d.id,j.lease,j.attempts
                """,(r,i)->new Job(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),
                r.getObject(4,UUID.class),r.getInt(5)),model);
        if (jobs.isEmpty()) return;
        Job job = jobs.getFirst();
        var rows = sql.query("""
                SELECT c.id,c.content FROM document_chunks c JOIN documents d ON c.document_id=d.id
                WHERE d.id=? AND d.user_id=? AND d.status='READY'
                   AND NOT EXISTS (SELECT 1 FROM chunk_embeddings WHERE chunk_id=c.id AND model_id=?)
                ORDER BY c.ordinal LIMIT 2
                """,(r,i)->new Input(r.getObject(1,UUID.class),r.getString(2)),job.document(),job.owner(),model);
        if (rows.isEmpty()) {
            sql.update("UPDATE research_jobs SET state='INDEXED',lease=NULL WHERE id=? AND lease=?",job.id(),job.lease());
            return;
        }
        UUID usage;
        try {
            usage=ledger.reserve(job.owner(),"INDEX",vector.model());
        } catch (AccountProblem exhausted) {
            sql.update("""
                    UPDATE research_jobs SET state='LIMITED',attempts=0,lease=NULL,
                        available_at=date_trunc('day',now(),'UTC')+interval '1 day'
                    WHERE id=? AND lease=?
                    """,job.id(),job.lease());
            return;
        }
        long start=System.nanoTime();
        try {
            var item=rows.getFirst();
            var result=models.embed(item.text());
            tx.executeWithoutResult(status -> {
                if (sql.update("""
                        UPDATE research_jobs SET state=?,lease=NULL,attempts=0,available_at=now()
                        WHERE id=? AND lease=?
                        """,rows.size()==1?"INDEXED":"QUEUED",job.id(),job.lease())==0) return;
                sql.update("""
                        INSERT INTO chunk_embeddings(chunk_id,model_id,embedding)
                        VALUES (?,?,?::vector) ON CONFLICT DO NOTHING
                        """,item.chunk(),model,Arrays.toString(result.values()));
            });
            ledger.finish(usage,start,"INDEXED",result.tokens(),0);
        } catch (RuntimeException failure) {
            ledger.finish(usage,start,"FAILED",null,null);
            sql.update("""
                    UPDATE research_jobs SET state=?,lease=NULL,available_at=now()+interval '15 seconds'
                    WHERE id=? AND lease=?
                    """,job.attempt()>=3?"FAILED":"QUEUED",job.id(),job.lease());
        }
    }
}

@Component
@ConditionalOnProperty(name="luma.research.enabled",havingValue="true")
@ConditionalOnProperty(name="luma.research.worker",matchIfMissing=true)
class ResearchWorker {
    private final ResearchIndex index;
    ResearchWorker(ResearchIndex index) { this.index=index; }

    @Scheduled(fixedDelay=1200)
    void poll() { index.tick(); }
}
