package com.luma.documents;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
class DocumentService {
    private final JdbcTemplate sql;
    private final DocumentSettings settings;
    private final DocumentStorage storage;
    private final TransactionTemplate tx;

    DocumentService(JdbcTemplate sql, DocumentSettings settings, DocumentStorage storage, TransactionTemplate tx) {
        this.sql = sql;
        this.settings = settings;
        this.storage = storage;
        this.tx = tx;
    }

    record View(UUID id, String label, String format, long bytes, String folder, String status, String failure,
                Integer pages, int chunks, long version, Instant createdAt, boolean retryable) {}
    record Listing(List<View> items, List<String> folders, int maxBytes, boolean more) {}
    record Passage(UUID documentId, int index, int page, String content) {}

    private static final String SELECT = """
            SELECT id,display_name,format,size_bytes,folder,status,failure_code,page_count,
                (SELECT count(*) FROM document_chunks WHERE document_id=d.id),version,created_at
            FROM documents d WHERE user_id=?
            """;

    private View map(ResultSet rs, int index) throws SQLException {
        String failure = rs.getString(7);
        String status = rs.getString(6);
        return new View(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4),
                rs.getString(5), status, failure, rs.getObject(8, Integer.class), rs.getInt(9),
                rs.getLong(10), rs.getTimestamp(11).toInstant(),
                "FAILED".equals(status) && "PROCESSING_ERROR".equals(failure));
    }

    @Transactional(readOnly=true)
    public Listing list(UUID user, String q, String folder, int page, int size) {
        var rows = sql.query(SELECT + """
                 AND strpos(lower(display_name),lower(?))>0 AND (?='' OR folder=?)
                 ORDER BY created_at DESC,id LIMIT ? OFFSET ?
                """, this::map, user, q.strip(), folder, folder, size + 1, page * size);
        var folders = sql.queryForList("""
                SELECT DISTINCT folder FROM documents WHERE user_id=? AND folder<>'' ORDER BY folder
                """, String.class, user);
        return new Listing(rows.stream().limit(size).toList(), folders, settings.maxBytes(), rows.size()>size);
    }

    public View get(UUID user, UUID id) {
        return sql.query(SELECT + " AND id=?", this::map, user, id)
                .stream().findFirst().orElseThrow(this::missing);
    }

    public List<Passage> preview(UUID user, UUID id, int page, int size) {
        if (!get(user, id).status().equals("READY")) throw conflict("Text is not ready yet.");
        return sql.query("""
                SELECT ordinal,page_start,content FROM document_chunks c JOIN documents d ON d.id=c.document_id
                WHERE d.user_id=? AND d.id=? AND d.status='READY' ORDER BY ordinal LIMIT ? OFFSET ?
                """, (rs,i) -> new Passage(id,rs.getInt(1),rs.getInt(2),rs.getString(3)),user,id,size,page*size);
    }

    // Reserve a durable record before any external I/O. A crash cannot leave an untracked key.
    public View upload(UUID user, MultipartFile file, Document.RightsBasis rights, String folder) {
        var upload = UploadValidation.validate(file, settings.maxBytes());
        UUID key = UUID.randomUUID();
        UUID id = tx.execute(reservation -> {
            com.luma.common.WorkCapacity.document(sql,user);
            return sql.query("""
                INSERT INTO documents(user_id,display_name,format,size_bytes,storage_key,checksum,
                    rights_basis,folder,status,available_at)
                VALUES (?,?,?,?,?,?,?,?,'UPLOADING',now()+interval '5 minutes')
                ON CONFLICT (user_id,checksum) DO NOTHING RETURNING id
                """, (rs,i) -> rs.getObject(1, UUID.class), user, upload.name(), upload.format(),
                upload.bytes().length, key.toString(), upload.checksum(), rights.name(), folder(folder))
                .stream().findFirst().orElseThrow(() -> conflict("This file is already in your documents."));
        });
        try {
            return tx.execute(status -> {
                // Serialize file creation with account deletion and the abandoned upload sweeper.
                if (sql.queryForList("""
                        SELECT id FROM documents WHERE id=? AND user_id=? AND status='UPLOADING' FOR UPDATE
                        """, UUID.class, id, user).isEmpty()) throw missing();
                try {
                    storage.put(key, upload.bytes());
                } catch (IOException | RuntimeException error) {
                    throw new AccountProblem(HttpStatus.SERVICE_UNAVAILABLE, "Storage unavailable. Try uploading again.");
                }
                sql.update("UPDATE documents SET status='PENDING',available_at=now() WHERE id=?", id);
                return get(user,id);
            });
        } catch (RuntimeException error) {
            sql.update("DELETE FROM documents WHERE id=? AND user_id=? AND status='UPLOADING'", id, user);
            throw error;
        }
    }

    @Transactional
    public View edit(UUID user, UUID id, long version, String name, String folder) {
        int changed = sql.update("""
                UPDATE documents SET display_name=?, folder=? WHERE id=? AND user_id=? AND version=?
                """, UploadValidation.title(name), folder(folder), id, user, version);
        changed(changed, user, id);
        return get(user,id);
    }

    @Transactional
    public View retry(UUID user, UUID id, long version) {
        com.luma.common.WorkCapacity.document(sql,user);
        int changed = sql.update("""
                UPDATE documents SET status='PENDING',lease=NULL,available_at=now(),attempts=0,failure_code=NULL
                WHERE id=? AND user_id=? AND version=? AND status='FAILED' AND failure_code='PROCESSING_ERROR'
                """, id,user,version);
        changed(changed,user,id);
        return get(user,id);
    }

    @Transactional
    public void remove(UUID user, UUID id, long version) {
        changed(sql.update("DELETE FROM documents WHERE id=? AND user_id=? AND version=?",id,user,version),user,id);
    }

    private void changed(int count, UUID user, UUID id) {
        if (count == 0) {
            get(user,id);
            throw conflict("This document changed or cannot be edited in its current state. Refresh and try again.");
        }
    }

    private String folder(String folder) {
        return folder.isBlank() ? "" : UploadValidation.title(folder);
    }

    private AccountProblem missing() {
        return new AccountProblem(HttpStatus.NOT_FOUND, "Document not found.");
    }

    private AccountProblem conflict(String message) {
        return new AccountProblem(HttpStatus.CONFLICT, message);
    }
}
