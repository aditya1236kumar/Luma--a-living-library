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
    private final int globalQuestions;
    private final int globalChunks;

    UsageLedger(JdbcTemplate sql, ResearchSettings settings,
            @org.springframework.beans.factory.annotation.Value("${luma.research.global-questions}") int globalQuestions,
            @org.springframework.beans.factory.annotation.Value("${luma.research.global-chunks}") int globalChunks) {
        this.sql = sql;
        this.settings = settings;
        if (globalQuestions < 0 || globalChunks < 0) {
            throw new IllegalArgumentException("Daily AI budgets cannot be negative");
        }
        this.globalQuestions = globalQuestions;
        this.globalChunks = globalChunks;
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
        int cap = operation.equals("ASK") ? globalQuestions : globalChunks;
        // The unique key serializes competing servers, even on the first call of the day.
        if (cap == 0 || sql.update("""
                INSERT INTO ai_daily_budget(usage_day,operation,units)
                VALUES ((now() AT TIME ZONE 'UTC')::date,?,1)
                ON CONFLICT (usage_day,operation) DO UPDATE SET units=ai_daily_budget.units+1
                WHERE ai_daily_budget.units < ?
                """, operation, cap) == 0) {
            throw new AccountProblem(HttpStatus.TOO_MANY_REQUESTS,
                    "Daily service AI budget reached. Resets at midnight UTC.");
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
