package com.luma.common;

import java.util.UUID;
import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Serialize admission across processes. Release the transaction lock before storage or inference. */
public final class WorkCapacity {
    private WorkCapacity() {}

    private static void lock(JdbcTemplate sql, int queue) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("No transaction");
        sql.query("SELECT pg_advisory_xact_lock(112233,?)", row -> { }, queue);
    }

    public static void document(JdbcTemplate sql, UUID owner) {
        lock(sql, 1);
        sql.query("""
                SELECT count(*),count(*) FILTER (WHERE user_id=?) FROM documents
                WHERE status IN ('UPLOADING','PENDING','PROCESSING') AND format IS NOT NULL
                """, row -> {
            if (row.getLong(2)>=8) throw new AccountProblem(HttpStatus.TOO_MANY_REQUESTS,
                    "Wait for one of your pending documents to finish.");
            if (row.getLong(1)>=128) throw full();
        },owner);
    }

    public static int indexSlots(JdbcTemplate sql, UUID model) {
        lock(sql, 2);
        return Math.max(0,256-sql.queryForObject("""
                SELECT count(*) FROM research_jobs WHERE model_id=? AND state IN ('QUEUED','INDEXING','LIMITED')
                """, Integer.class,model));
    }

    public static AccountProblem full() {
        return new AccountProblem(HttpStatus.SERVICE_UNAVAILABLE,"Processing queue full. Try again later.");
    }
}
