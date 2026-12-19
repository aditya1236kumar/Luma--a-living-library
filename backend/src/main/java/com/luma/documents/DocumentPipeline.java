package com.luma.documents;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class DocumentPipeline {
    private static final Logger LOG = LoggerFactory.getLogger(DocumentPipeline.class);
    private final JdbcTemplate sql;
    private final TransactionTemplate tx;
    private final DocumentStorage storage;
    private final DocumentSettings settings;
    private final PdfReader pdf;

    DocumentPipeline(JdbcTemplate sql, TransactionTemplate tx, DocumentStorage storage,
                     DocumentSettings settings, PdfReader pdf) {
        this.sql = sql;
        this.tx = tx;
        this.storage = storage;
        this.settings = settings;
        this.pdf = pdf;
    }

    private record Job(UUID id, UUID key, String format, int bytes, String checksum, UUID lease, int attempts) {}

    void processNext() {
        // Recover interrupted uploads. A live writer holds a row lock until storage completes.
        sql.update("""
                DELETE FROM documents WHERE id IN (SELECT id FROM documents
                WHERE status='UPLOADING' AND format IS NOT NULL AND available_at<=now()
                LIMIT 10 FOR UPDATE SKIP LOCKED)
                """);
        var jobs = sql.query("""
                UPDATE documents SET status='PROCESSING',lease=gen_random_uuid(),
                    attempts=attempts+1,available_at=now()+interval '4 minutes'
                WHERE id=(SELECT id FROM documents WHERE status IN ('PENDING','PROCESSING')
                    AND format IS NOT NULL AND available_at<=now()
                    ORDER BY available_at,created_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING id,storage_key,format,size_bytes,checksum,lease,attempts
                """, (rs,i) -> new Job(rs.getObject(1, UUID.class), UUID.fromString(rs.getString(2)),
                rs.getString(3), rs.getInt(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getInt(7)));
        if (jobs.isEmpty()) return;
        Job job = jobs.getFirst();
        try {
            if (job.attempts() > 3) throw new TextChunks.Rejected("PROCESSING_ERROR");
            byte[] bytes = storage.read(job.key(), job.bytes());
            if (bytes.length != job.bytes() || !UploadValidation.digest(bytes).equals(job.checksum())) {
                throw new TextChunks.Rejected("CHECKSUM_MISMATCH");
            }
            var pages = job.format().equals("PDF") ? pdf.extract(bytes) : List.of(UploadValidation.decode(bytes));
            var chunks = TextChunks.split(pages, settings.chunkSize(), settings.overlap());
            tx.executeWithoutResult(status -> publish(job, pages.size(), chunks));
        } catch (TextChunks.Rejected error) {
            String code = error.getMessage();
            fail(job, code.equals("NO_TEXT") && job.format().equals("PDF") ? "OCR_REQUIRED" : "FAILED", code);
        } catch (IOException | RuntimeException error) {
            LOG.warn("Document attempt failed ({})", error.getClass().getSimpleName());
            fail(job, job.attempts() < 3 ? "PENDING" : "FAILED", "PROCESSING_ERROR");
        }
    }

    private void fail(Job job, String state, String code) {
        sql.update("""
                UPDATE documents SET status=?,failure_code=?,lease=NULL,
                    available_at=now()+interval '10 seconds'*attempts WHERE id=? AND lease=?
                """, state, code, job.id(), job.lease());
    }

    private void publish(Job job, int pages, List<TextChunks.Chunk> chunks) {
        // A delete or a newer claim invalidates the old worker's right to publish.
        int updated = sql.update("""
                UPDATE documents SET status='READY',page_count=?,lease=NULL,failure_code=NULL
                WHERE id=? AND lease=? AND status='PROCESSING'
                """, pages, job.id(), job.lease());
        if (updated == 0) return;
        sql.update("DELETE FROM document_chunks WHERE document_id=?", job.id());
        sql.batchUpdate("""
                INSERT INTO document_chunks(document_id,ordinal,page_start,page_end,content)
                VALUES (?,?,?,?,?)
                """, chunks, 100, (ps,chunk) -> {
            ps.setObject(1, job.id());
            ps.setInt(2, chunk.index());
            ps.setInt(3, chunk.page());
            ps.setInt(4, chunk.page());
            ps.setString(5, chunk.content());
        });
    }

    void cleanup() {
        var keys = sql.queryForList("""
                UPDATE document_file_deletions SET attempts=attempts+1,
                    available_at=now()+interval '15 seconds'*least(attempts+1,240)
                WHERE id=(SELECT id FROM document_file_deletions WHERE available_at<=now()
                    ORDER BY available_at LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING storage_key
                """, String.class);
        for (String key : keys) {
            try {
                storage.delete(UUID.fromString(key));
                sql.update("DELETE FROM document_file_deletions WHERE storage_key=?", key);
            } catch (IOException | RuntimeException error) {
                LOG.warn("Document file cleanup will retry ({})", error.getClass().getSimpleName());
            }
        }
    }
}
