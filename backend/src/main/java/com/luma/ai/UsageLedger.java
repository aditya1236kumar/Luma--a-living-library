package com.luma.ai;

import com.luma.auth.AccountProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UsageLedger {
    private final JdbcTemplate sql;
    private final ResearchSettings settings;

    UsageLedger(JdbcTemplate sql, ResearchSettings settings) {
        this.sql = sql;
        this.settings = settings;
    }

    private static final String USED = """
            SELECT coalesce(sum(units),0) FROM research_usage WHERE user_id=? AND operation=?
            AND created_at >= date_trunc('day',now(),'UTC')
            """;

    int used(UUID owner, String type) {
        return sql.queryForObject(USED, Integer.class, owner, type);
    }

    @Transactional
    public UUID reserve(UUID owner, String operation, String model) {
        sql.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",UUID.class,owner);
        int max = operation.equals("ASK") ? settings.dailyQuestions() : settings.dailyChunks();
        if (used(owner,operation) >= max) {
            throw new AccountProblem(HttpStatus.TOO_MANY_REQUESTS,"Daily AI limit reached. Resets at midnight UTC.");
        }
        return sql.queryForObject("""
                INSERT INTO research_usage(user_id,operation,model_key,units) VALUES (?,?,?,1) RETURNING id
                """,UUID.class,owner,operation,model);
    }

    void finish(UUID id, long start, String outcome, Integer input, Integer output) {
        sql.update("""
                UPDATE research_usage SET outcome=?,elapsed_ms=?,input_tokens=?,output_tokens=? WHERE id=?
                """,outcome,millis(start),input,output,id);
    }

    static long millis(long start) {
        return (System.nanoTime()-start)/1_000_000;
    }
}
