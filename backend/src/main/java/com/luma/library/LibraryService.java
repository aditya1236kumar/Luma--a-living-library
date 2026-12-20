package com.luma.library;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.luma.auth.AccountProblem;
import com.luma.books.BookEditionRepository;
import com.luma.books.BookRepository;
import com.luma.books.discovery.BookProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class LibraryService {
    private static final Set<String> DEFAULTS = Set.of("want to read", "currently reading",
            "completed", "on hold", "dropped", "favorites", "all books");
    private final JdbcTemplate sql;
    private final BookEditionRepository editions;
    private final BookRepository books;
    private final BookProvider provider;

    LibraryService(JdbcTemplate sql, BookEditionRepository editions, BookRepository books, BookProvider provider) {
        this.sql = sql;
        this.editions = editions;
        this.books = books;
        this.provider = provider;
    }

    record Shelf(UUID id, String name, long version) {}
    record Organization(String view, List<Shelf> shelves) {}
    record Entry(String isbn, String status, int percent, long version, String workId, String title,
                 String author, Integer year, Integer coverId, boolean favorite, Integer currentPage,
                 Integer totalPages, LocalDate startedOn, LocalDate completedOn, Integer rating,
                 String review, UUID[] shelfIds, String[] tags, String[] authors, String[] subjects, UUID cursor) {}

    @Transactional(readOnly = true)
    public List<Entry> entries(UUID user, int page, int size, String q, ReadingProgress.Status status,
                               UUID shelf, String tag, boolean favorites, UUID after, boolean editionsOnly) {
        String state = status == null ? "" : status.name();
        return sql.query("""
                WITH selected AS MATERIALIZED (
                SELECT p.* FROM reading_progress p
                WHERE p.user_id=? AND (?='' OR p.status=?) AND (NOT ? OR p.favorite)
                  AND (?::uuid IS NULL OR EXISTS (SELECT 1 FROM bookshelf_items i JOIN bookshelves s
                       ON i.bookshelf_id=s.id WHERE s.user_id=p.user_id AND s.id=? AND i.book_id=p.book_id))
                  AND (?='' OR EXISTS (SELECT 1 FROM reading_tags t
                       WHERE t.progress_id=p.id AND lower(t.label)=lower(?)))
                  AND (?::uuid IS NULL OR p.id>?)
                  AND (NOT ? OR EXISTS (SELECT FROM book_editions WHERE book_id=p.book_id))
                  AND (?='' OR EXISTS (
                      SELECT FROM books b WHERE b.id=p.book_id AND
                      strpos(lower(concat_ws(' ',b.title,
                        (SELECT string_agg(a.name, ', ' ORDER BY ba.credit_order)
                         FROM book_authors ba JOIN authors a ON a.id=ba.author_id WHERE ba.book_id=b.id),
                        (SELECT min(isbn) FROM book_editions WHERE book_id=b.id))),lower(?))>0))
                ORDER BY p.id LIMIT ? OFFSET ?
                )
                SELECT e.isbn,p.status,p.percent,p.version,b.external_id,b.title,credits.names,
                       b.first_published_year,b.cover_id,p.favorite,p.current_page,p.total_pages,
                       p.started_on,p.completed_on,r.stars,v.body,
                       ARRAY(SELECT s.id FROM bookshelves s JOIN bookshelf_items i ON s.id=i.bookshelf_id
                             WHERE i.book_id=p.book_id AND s.user_id=p.user_id ORDER BY s.id),
                       ARRAY(SELECT label FROM reading_tags WHERE progress_id=p.id ORDER BY lower(label)),
                       ARRAY(SELECT a.name FROM book_authors ba JOIN authors a ON a.id=ba.author_id
                             WHERE ba.book_id=b.id ORDER BY ba.credit_order),
                       ARRAY(SELECT c.name FROM book_categories bc JOIN categories c ON c.id=bc.category_id
                             WHERE bc.book_id=b.id ORDER BY c.name),p.id
                FROM selected p JOIN books b ON b.id=p.book_id
                LEFT JOIN LATERAL (SELECT isbn FROM book_editions WHERE book_id=b.id ORDER BY isbn LIMIT 1) e ON true
                LEFT JOIN LATERAL (SELECT string_agg(a.name, ', ' ORDER BY ba.credit_order) AS names
                      FROM book_authors ba JOIN authors a ON a.id=ba.author_id WHERE ba.book_id=b.id) credits ON true
                LEFT JOIN ratings r ON r.book_id=p.book_id AND r.user_id=p.user_id
                LEFT JOIN reviews v ON v.book_id=p.book_id AND v.user_id=p.user_id
                ORDER BY p.id
                """, (rs, i) -> new Entry(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getLong(4),
                        rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getObject(8, Integer.class), rs.getObject(9, Integer.class), rs.getBoolean(10),
                        rs.getObject(11, Integer.class), rs.getObject(12, Integer.class),
                        rs.getObject(13, LocalDate.class), rs.getObject(14, LocalDate.class),
                        rs.getObject(15, Integer.class), rs.getString(16),
                        (UUID[]) rs.getArray(17).getArray(), (String[]) rs.getArray(18).getArray(),
                        (String[]) rs.getArray(19).getArray(), (String[]) rs.getArray(20).getArray(),rs.getObject(21,UUID.class)),
                user, state, state, favorites, shelf, shelf, tag.strip(), tag.strip(), after, after, editionsOnly, q.strip(), q.strip(), size, page * size);
    }

    @Transactional(readOnly = true)
    public Organization organization(UUID user) {
        return new Organization(sql.queryForObject("SELECT library_view FROM users WHERE id=?", String.class, user),
                sql.query("SELECT id,name,version FROM bookshelves WHERE user_id=? ORDER BY lower(name),id",
                        (rs,i) -> new Shelf(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)), user));
    }

    public void view(UUID user, PersonalLibraryController.Layout view) {
        sql.update("UPDATE users SET library_view=? WHERE id=?", view.name(), user);
    }

    public Shelf shelf(UUID user, UUID id, Long version, String raw) {
        String name = raw.strip().replaceAll("\\s+", " ");
        if (DEFAULTS.contains(name.toLowerCase(Locale.ROOT))) {
            throw new AccountProblem(HttpStatus.BAD_REQUEST, "Choose a name outside the default shelves.");
        }
        if (id == null) {
            var created = sql.queryForObject("INSERT INTO bookshelves(user_id,name) VALUES (?,?) RETURNING id",
                    UUID.class, user, name);
            return new Shelf(created, name, 0);
        }
        checkShelf(user, id, version);
        sql.update("UPDATE bookshelves SET name=? WHERE user_id=? AND id=?", name, user, id);
        return new Shelf(id, name, version + 1);
    }

    public void deleteShelf(UUID user, UUID id, long version) {
        checkShelf(user, id, version);
        sql.update("DELETE FROM bookshelves WHERE user_id=? AND id=?", user, id);
    }

    private void checkShelf(UUID user, UUID id, long version) {
        var existing = sql.queryForList("SELECT version FROM bookshelves WHERE user_id=? AND id=? FOR UPDATE",
                Long.class, user, id);
        if (existing.isEmpty()) throw missing();
        if (existing.getFirst() != version) throw conflict();
    }

    private UUID bookId(String key) {
        if (provider.validId(key)) {
            return books.findByProviderAndExternalId(provider.name(), key).orElseThrow(LibraryService::missing).getId();
        }
        return editions.findByIsbn(key).orElseThrow(LibraryService::missing).getBook().getId();
    }

    record OwnedBook(UUID id, UUID book, long version, Integer pages) {}

    OwnedBook owned(UUID user, String key) {
        UUID book = bookId(key);
        return sql.query("""
                SELECT id,version,total_pages FROM reading_progress WHERE user_id=? AND book_id=? FOR UPDATE
                """, (rs,i) -> new OwnedBook(rs.getObject(1, UUID.class), book, rs.getLong(2),
                rs.getObject(3, Integer.class)), user, book).stream().findFirst().orElseThrow(LibraryService::missing);
    }

    public void save(UUID user, String key, LibraryUpdate u) {
        UUID book;
        UUID progress;
        if (u.version() == null) {
            book = bookId(key);
            progress = sql.queryForObject("""
                    INSERT INTO reading_progress(user_id,book_id,status,percent,favorite,current_page,
                            total_pages,started_on,completed_on) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id
                    """, UUID.class, user, book, u.status().name(), u.percent(), Boolean.TRUE.equals(u.favorite()),
                    u.currentPage(), u.totalPages(), u.startedOn(), u.completedOn());
        } else {
            var row = owned(user, key);
            if (row.version() != u.version()) throw conflict();
            book = row.book();
            progress = row.id();
            sql.update("""
                    UPDATE reading_progress SET status=?,percent=?,favorite=coalesce(?,favorite),
                        current_page=?,total_pages=?,started_on=?,completed_on=? WHERE id=? AND user_id=?
                    """, u.status().name(), u.percent(), u.favorite(), u.currentPage(), u.totalPages(),
                    u.startedOn(), u.completedOn(), progress, user);
        }
        if (u.shelfIds() != null) {
            clearMembership(user, book);
            for (UUID shelf : u.shelfIds()) {
                if (sql.update("""
                        INSERT INTO bookshelf_items (bookshelf_id,book_id)
                        SELECT id,? FROM bookshelves WHERE id=? AND user_id=?
                        """, book, shelf, user) != 1) throw missing();
            }
        }
        if (u.tags() != null) {
            sql.update("DELETE FROM reading_tags WHERE progress_id=?", progress);
            for (String label : u.tags()) {
                sql.update("INSERT INTO reading_tags(progress_id,label) VALUES (?,?)", progress, label.strip());
            }
        }
        if (u.rating() == null) {
            sql.update("DELETE FROM ratings WHERE user_id=? AND book_id=?", user, book);
        } else {
            sql.update("""
                    INSERT INTO ratings(user_id,book_id,stars) VALUES (?,?,?)
                    ON CONFLICT(user_id,book_id) DO UPDATE SET stars=excluded.stars
                    """, user, book, u.rating());
        }
        if (u.review() == null || u.review().isBlank()) {
            sql.update("DELETE FROM reviews WHERE user_id=? AND book_id=?", user, book);
        } else {
            sql.update("""
                    INSERT INTO reviews(user_id,book_id,body) VALUES (?,?,?)
                    ON CONFLICT(user_id,book_id) DO UPDATE SET body=excluded.body
                    """, user, book, u.review().strip());
        }
    }

    private void clearMembership(UUID user, UUID book) {
        sql.update("""
                DELETE FROM bookshelf_items i USING bookshelves s
                WHERE i.bookshelf_id=s.id AND s.user_id=? AND i.book_id=?
                """, user, book);
    }

    public void remove(UUID user, String key, long version) {
        var row = owned(user, key);
        if (row.version() != version) throw conflict();
        clearMembership(user, row.book());
        sql.update("DELETE FROM ratings WHERE user_id=? AND book_id=?", user, row.book());
        sql.update("DELETE FROM reviews WHERE user_id=? AND book_id=?", user, row.book());
        sql.update("DELETE FROM notes WHERE user_id=? AND book_id=?", user, row.book());
        sql.update("""
                DELETE FROM bookmarks WHERE user_id=? AND
                    (book_id=? OR edition_id IN (SELECT id FROM book_editions WHERE book_id=?))
                """, user, row.book(), row.book());
        sql.update("DELETE FROM reading_progress WHERE id=? AND user_id=?", row.id(), user);
    }

    static AccountProblem missing() {
        return new AccountProblem(HttpStatus.NOT_FOUND, "Library item not found.");
    }

    static AccountProblem conflict() {
        return new AccountProblem(HttpStatus.CONFLICT, "Your library has changed. Refresh and try again.");
    }
}
