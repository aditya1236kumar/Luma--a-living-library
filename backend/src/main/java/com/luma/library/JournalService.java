package com.luma.library;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.sql.Timestamp;

import com.luma.auth.AccountProblem;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class JournalService {
    enum Kind {
        notes("notes","user_id=? AND book_id=?", "body,NULL::int,NULL::timestamptz,NULL::timestamptz,NULL::int", "updated_at"),
        bookmarks("bookmarks","user_id=? AND (book_id=? OR edition_id IN (SELECT id FROM book_editions WHERE book_id=?))",
                "NULL::text,page_number,NULL::timestamptz,NULL::timestamptz,NULL::int","page_number"),
        sessions("reading_sessions","progress_id=?", "NULL::text,NULL::int,started_at,ended_at,pages_read","started_at");

        final String table, scope, projection, order;

        Kind(String table, String scope, String projection, String order) {
            this.table = table;
            this.scope = scope;
            this.projection = projection;
            this.order = order;
        }

        List<Object> parameters(UUID owner, LibraryService.OwnedBook row) {
            return new java.util.ArrayList<>(switch (this) {
                case notes -> List.of(owner, row.book());
                case bookmarks -> List.of(owner, row.book(), row.book());
                case sessions -> List.of(row.id());
            });
        }
    }

    record Item(UUID id, long version, String body, Integer pageNumber, Instant startedAt, Instant endedAt, Integer pagesRead) {}
    record Input(@Size(max=10000) String body, @Positive Integer pageNumber,
                 @PastOrPresent Instant startedAt, @PastOrPresent Instant endedAt, @Positive Integer pagesRead) {
        void check(Kind kind, Integer total) {
            boolean valid = switch (kind) {
                case notes -> body != null && !body.isBlank() && pageNumber == null && startedAt == null && endedAt == null;
                case bookmarks -> pageNumber != null && (total == null || pageNumber <= total)
                        && body == null && startedAt == null && endedAt == null;
                case sessions -> body == null && pageNumber == null && startedAt != null
                        && endedAt != null && endedAt.isAfter(startedAt);
            };
            if (!valid || kind != Kind.sessions && pagesRead != null) throw new AccountProblem(HttpStatus.BAD_REQUEST, "Check the journal entry values.");
        }
    }

    private final LibraryService library;
    private final JdbcTemplate sql;

    JournalService(LibraryService library, JdbcTemplate sql) {
        this.library = library;
        this.sql = sql;
    }

    public List<Item> list(UUID user, String key, Kind kind, int page, int size) {
        var params = kind.parameters(user, library.owned(user, key));
        params.add(size);
        params.add(page * size);
        // All SQL fragments come from the closed enum. User data is always bound.
        return sql.query("SELECT id,version," + kind.projection + " FROM " + kind.table
                + " WHERE " + kind.scope + " ORDER BY " + kind.order + " DESC,id LIMIT ? OFFSET ?",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getLong(2), rs.getString(3),
                        rs.getObject(4, Integer.class), kind == Kind.sessions ? rs.getTimestamp(5).toInstant() : null,
                        kind == Kind.sessions ? rs.getTimestamp(6).toInstant() : null,
                        rs.getObject(7, Integer.class)), params.toArray());
    }

    private void check(UUID user, LibraryService.OwnedBook row, Kind kind, UUID id, long version) {
        var params = kind.parameters(user, row);
        params.add(id);
        var versions = sql.queryForList("SELECT version FROM " + kind.table + " WHERE " + kind.scope
                + " AND id=? FOR UPDATE", Long.class, params.toArray());
        if (versions.isEmpty()) throw LibraryService.missing();
        if (versions.getFirst() != version) throw LibraryService.conflict();
    }

    public void delete(UUID user, String key, Kind kind, UUID id, long version) {
        check(user, library.owned(user, key), kind, id, version);
        sql.update("DELETE FROM " + kind.table + " WHERE id=?", id);
    }

    public Item write(UUID user, String key, Kind kind, UUID existing, Long version, Input input) {
        var row = library.owned(user, key);
        input.check(kind, row.pages());
        boolean create = existing == null;
        if (!create) check(user, row, kind, existing, version);
        UUID id = create ? UUID.randomUUID() : existing;
        switch (kind) {
            case notes -> {
                if (create) sql.update("INSERT INTO notes(id,user_id,book_id,body) VALUES (?,?,?,?)",
                        id, user, row.book(), input.body());
                else sql.update("UPDATE notes SET body=? WHERE id=?", input.body(), id);
            }
            case bookmarks -> {
                if (create) sql.update("INSERT INTO bookmarks(id,user_id,book_id,page_number) VALUES (?,?,?,?)",
                        id, user, row.book(), input.pageNumber());
                else sql.update("UPDATE bookmarks SET page_number=? WHERE id=?", input.pageNumber(), id);
            }
            case sessions -> {
                var start = Timestamp.from(input.startedAt());
                var end = Timestamp.from(input.endedAt());
                if (create) sql.update("INSERT INTO reading_sessions(id,progress_id,started_at,ended_at,pages_read) VALUES (?,?,?,?,?)",
                        id, row.id(), start, end, input.pagesRead());
                else sql.update("UPDATE reading_sessions SET started_at=?,ended_at=?,pages_read=? WHERE id=?",
                        start, end, input.pagesRead(), id);
            }
        }
        return new Item(id, create ? 0 : version + 1, input.body(), input.pageNumber(), input.startedAt(), input.endedAt(), input.pagesRead());
    }
}
