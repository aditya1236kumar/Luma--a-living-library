package com.luma.books.discovery;

import java.util.UUID;
import com.luma.books.BookRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Fetch metadata before opening a write transaction, and only on the first save. */
@Service
public class WorkImport {
    private final BookRepository books;
    private final BookProvider provider;
    private final CatalogService catalog;
    private final JdbcTemplate sql;
    private final TransactionTemplate transaction;

    WorkImport(BookRepository books, BookProvider provider, CatalogService catalog,
               JdbcTemplate sql, TransactionTemplate transaction) {
        this.books = books;
        this.provider = provider;
        this.catalog = catalog;
        this.sql = sql;
        this.transaction = transaction;
    }

    public void ensureKnown(String key) {
        if (books.findByProviderAndExternalId(provider.name(), key).isPresent()) return;
        var work = catalog.resolve(key);
        transaction.executeWithoutResult(status -> persist(work));
    }

    private void persist(BookProvider.Work work) {
        String isbn = work.edition().isbn();
        if (isbn != null) {
            sql.update("""
                    UPDATE books b SET provider=?,external_id=?,cover_id=?
                    FROM book_editions e WHERE e.isbn=? AND e.book_id=b.id AND b.provider IS NULL
                    """, provider.name(), work.id(), work.coverId(), isbn);
        }
        var inserted = sql.query("""
                INSERT INTO books (provider,external_id,title,first_published_year,cover_id)
                VALUES (?,?,left(?,500),?,?) ON CONFLICT(provider,external_id) DO NOTHING RETURNING id
                """, (rs,i) -> rs.getObject(1, UUID.class), provider.name(), work.id(), work.title(),
                work.year(), work.coverId());
        if (inserted.isEmpty()) return;
        UUID id = inserted.getFirst();
        // Stable insertion order avoids lock inversions across concurrent imports.
        for (String subject : work.subjects().stream().filter(s -> s.length() <= 100 && !s.isBlank()
                && s.chars().noneMatch(Character::isISOControl)).sorted(String.CASE_INSENSITIVE_ORDER).toList()) {
            sql.update("INSERT INTO categories(name) VALUES (?) ON CONFLICT DO NOTHING", subject);
            sql.update("""
                    INSERT INTO book_categories(book_id,category_id)
                    SELECT ?,id FROM categories WHERE lower(btrim(name))=lower(btrim(?))
                    ON CONFLICT DO NOTHING
                    """, id, subject);
        }
        for (int i = 0; i < work.authors().size(); i++) {
            var authorKey = i < work.authorKeys().size() ? work.authorKeys().get(i) : null;
            UUID author = sql.queryForObject("""
                    INSERT INTO authors (name,open_library_id) VALUES (left(?,240),?)
                    ON CONFLICT (open_library_id) DO UPDATE SET name=authors.name RETURNING id
                    """, UUID.class, work.authors().get(i), authorKey);
            sql.update("""
                    INSERT INTO book_authors (book_id,author_id,credit_order) VALUES (?,?,?)
                    ON CONFLICT (book_id,author_id) DO NOTHING
                    """, id, author, i+1);
        }
    }
}
