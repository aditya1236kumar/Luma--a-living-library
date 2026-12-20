package com.luma;

import java.sql.SQLException;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.luma.books.Book;
import com.luma.books.BookEditionRepository;
import com.luma.books.BookRepository;
import com.luma.books.CategoryRepository;
import com.luma.documents.ChunkEmbeddingRepository;
import com.luma.documents.Document;
import com.luma.documents.DocumentChunk;
import com.luma.documents.DocumentChunkRepository;
import com.luma.documents.DocumentRepository;
import com.luma.documents.EmbeddingModelRepository;
import com.luma.documents.EmbeddingService;
import com.luma.documents.EmbeddingSettings;
import com.luma.library.ReadingProgress;
import com.luma.library.ReadingProgressRepository;
import com.luma.library.ReadingService;
import com.luma.users.User;
import com.luma.users.UserRepository;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.luma.library.ReadingProgress.Status.READING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class DatabaseTest extends DatabaseTestSupport {
    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired UserRepository users;
    @Autowired BookRepository books;
    @Autowired BookEditionRepository editions;
    @Autowired CategoryRepository categories;
    @Autowired ReadingProgressRepository progress;
    @Autowired ReadingService reading;
    @Autowired DocumentRepository documents;
    @Autowired DocumentChunkRepository chunks;
    @Autowired EmbeddingService embeddings;
    @Autowired EmbeddingModelRepository models;
    @Autowired ChunkEmbeddingRepository vectors;

    private User reader() {
        return users.save(new User(UUID.randomUUID() + "@example.invalid", "Test reader", null));
    }

    private Book work(String title) {
        return books.save(new Book(title, null, null, null));
    }

    // Each constraint failure aborts the PostgreSQL transaction until its savepoint is restored.
    private void reject(String sqlState, String sql, Object... values) {
        jdbc.execute("SAVEPOINT rejection");
        try {
            assertThatThrownBy(() -> jdbc.update(sql, values))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .rootCause().isInstanceOfSatisfying(SQLException.class,
                            error -> assertThat(error.getSQLState()).isEqualTo(sqlState));
        } finally {
            jdbc.execute("ROLLBACK TO SAVEPOINT rejection");
            jdbc.execute("RELEASE SAVEPOINT rejection");
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void flywayCanRevalidateAndRestartWithoutReapplyingMigrations() {
        flyway.validate();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("SELECT vector_dims('[1,2]'::vector)", Integer.class)).isEqualTo(2);
    }

    @Test
    void seedIsExplicitAndRepeatableAndEditionsShareTheWork() {
        var seed = new ResourceDatabasePopulator(new FileSystemResource("dev/seed.sql"));
        seed.execute(jdbc.getDataSource());
        seed.execute(jdbc.getDataSource());
        var book = editions.findByIsbn("9780441172719").orElseThrow().getBook();
        assertThat(book.getTitle()).isEqualTo("Dune");
        assertThat(categories.findByNameIgnoreCase(" science FICTION ")).isPresent();
        assertThat(users.findByEmail("READER@luma.invalid")).isPresent();
        reject("23505", "INSERT INTO users(email,display_name) VALUES ('READER@luma.invalid','Duplicate')");
        reject("23505", "INSERT INTO book_editions(book_id,isbn) VALUES (?, '9780441172719')", book.getId());
        reject("23505", "INSERT INTO book_authors(book_id,author_id,credit_order) SELECT book_id,author_id,2 FROM book_authors WHERE book_id=?", book.getId());
        reject("23503", "INSERT INTO book_categories(book_id,category_id) VALUES (?,?)", book.getId(), UUID.randomUUID());
    }

    @Test
    void oneReaderCanCollectOneWorkTwiceButHasOneProgressRecord() {
        var owner = reader();
        var book = work("Fixture");
        em.flush();
        UUID user = owner.getId(), id = book.getId();
        String shelf = "INSERT INTO bookshelves(user_id,name) VALUES (?,?) RETURNING id";
        UUID first = jdbc.queryForObject(shelf, UUID.class, user, "Travel");
        UUID second = jdbc.queryForObject(shelf, UUID.class, user, "Gifts");
        reject("23505", "INSERT INTO bookshelves(user_id,name) VALUES (?, ' travel ')", user);
        String item = "INSERT INTO bookshelf_items(bookshelf_id,book_id) VALUES (?,?)";
        jdbc.update(item, first, id);
        jdbc.update(item, second, id);
        reject("23505", item, first, id);
        String state = "INSERT INTO reading_progress(user_id,book_id,status,percent) VALUES (?,?,?,?)";
        reject("23514", state, user, id, "FINISHED", 99);
        reject("23514", state, user, id, "READING", 100);
        reject("23514", state, user, id, "TO_READ", 1);
        jdbc.update(state, user, id, "READING", 30);
        reject("23505", state, user, id, "TO_READ", 0);
        jdbc.update("DELETE FROM bookshelves WHERE id=?", first);
        assertThat(progress.findByUserIdAndBookId(user, id).orElseThrow().getPercent()).isEqualTo(30);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookshelf_items WHERE book_id=?", Integer.class, id)).isOne();
    }

    @Test
    void validatesReaderContributionsAndGoals() {
        var user = reader().getId();
        var book = work("Fixture").getId();
        em.flush();
        String rating = "INSERT INTO ratings(user_id,book_id,stars) VALUES (?,?,?)";
        reject("23514", rating, user, book, 6);
        jdbc.update(rating, user, book, 5);
        reject("23505", rating, user, book, 2);
        reject("23514", "INSERT INTO reviews(user_id,book_id,body) VALUES (?,?,'  ')", user, book);
        reject("23514", "INSERT INTO reading_goals(user_id,goal_year,target_books) VALUES (?,2026,0)", user);
        reject("23503", "INSERT INTO bookmarks(user_id,edition_id,page_number) VALUES (?,?,1)", user, UUID.randomUUID());
    }

    @Test
    void paginationKeepsReadersSeparateWithStableTieBreaking() {
        var one = reader();
        var two = reader();
        var first = work("One");
        progress.save(new ReadingProgress(one, first, READING, 30));
        progress.save(new ReadingProgress(one, work("Two"), READING, 70));
        progress.save(new ReadingProgress(two, first, READING, 15));
        em.flush();
        em.clear();

        var page = reading.shelf(one.getId(), READING, 0, 1);
        var next = reading.shelf(one.getId(), READING, 1, 1);
        assertThat(page.hasNext()).isTrue();
        assertThat(next.hasNext()).isFalse();
        assertThat(page.getContent().getFirst().bookId()).isNotEqualTo(next.getContent().getFirst().bookId());
        assertThat(reading.shelf(two.getId(), READING, 0, 20).getContent())
                .extracting(ReadingService.ShelfEntry::percent).containsExactly(15);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void aSessionAndItsProgressCommitOrRollBackTogether() {
        var owner = reader();
        var book = work("Session fixture");
        UUID user = owner.getId(), id = book.getId();
        try {
            var original = progress.save(new ReadingProgress(owner, book, READING, 5));
            Instant start = Instant.parse("2026-03-01T10:00:00Z");
            reading.recordSession(user, id, original.getVersion(), start, start.plusSeconds(600), 40);
            var saved = progress.findByUserIdAndBookId(user, id).orElseThrow();
            assertThat(saved.getVersion()).isEqualTo(original.getVersion() + 1);
            assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(saved.getCreatedAt());

            assertThatThrownBy(() -> reading.recordSession(user, id, saved.getVersion(),
                    start, start.plusSeconds(800), 60)).isInstanceOf(DataIntegrityViolationException.class);
            original.moveTo(READING, 22);
            assertThatThrownBy(() -> progress.save(original)).isInstanceOf(OptimisticLockingFailureException.class);
            assertThat(progress.findByUserIdAndBookId(user, id).orElseThrow().getPercent()).isEqualTo(40);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM reading_sessions WHERE progress_id=?",
                    Integer.class, saved.getId())).isOne();
        } finally {
            jdbc.update("DELETE FROM users WHERE id=?", user);
            jdbc.update("DELETE FROM books WHERE id=?", id);
        }
    }

    private Document document(User owner) {
        return documents.save(new Document(owner, "Test.pdf", UUID.randomUUID().toString(),
                1024, Document.RightsBasis.OWNED, Document.Status.PROCESSING));
    }

    @Test
    void databaseRejectsWrongVectorShapeAndDeletesDerivedData() {
        var user = reader();
        var document = document(user);
        var chunk = chunks.save(new DocumentChunk(document, 0, 1, 2, "Synthetic test passage."));
        em.flush();
        embeddings.store(user.getId(), chunk.getId(), new float[] {1, 2, 3});
        em.flush();
        em.clear();
        var model = models.findByModelKey(TEST_MODEL).orElseThrow();
        var stored = vectors.findByChunkIdAndModelIdAndChunkDocumentUserId(
                chunk.getId(), model.getId(), user.getId()).orElseThrow();
        assertThat(stored.getEmbedding()).containsExactly(1, 2, 3);
        reject("23503", "UPDATE chunk_embeddings SET embedding='[1,2]' WHERE id=?", stored.getId());
        reject("23514", "UPDATE document_chunks SET page_end=0 WHERE id=?", chunk.getId());
        jdbc.update("DELETE FROM documents WHERE id=?", document.getId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chunk_embeddings WHERE id=?",
                Integer.class, stored.getId())).isZero();
    }

    @Test
    void vectorsRequireBothCorrectConfigurationAndOwnership() {
        assertThatThrownBy(() -> new EmbeddingSettings("model", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> embeddings.store(UUID.randomUUID(), UUID.randomUUID(), new float[2]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRegisteredModelCannotChangeDimensions() {
        var owner = reader();
        var chunk = chunks.save(new DocumentChunk(document(owner), 0, 1, 1, "Test passage."));
        em.flush();
        models.register(TEST_MODEL, 2);
        assertThatThrownBy(() -> embeddings.store(owner.getId(), chunk.getId(), new float[3]))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Dimensions changed");
    }

    @Test
    void foreignReadersCannotEmbedPrivateChunks() {
        var chunk = chunks.save(new DocumentChunk(document(reader()), 0, 1, 1, "Private fixture."));
        em.flush();
        assertThatThrownBy(() -> embeddings.store(UUID.randomUUID(), chunk.getId(), new float[3]))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void conversationCanOnlyReferenceTheOwnersDocuments() {
        var owner = reader();
        var own = document(owner);
        var other = document(reader());
        em.flush();
        UUID chat = jdbc.queryForObject("INSERT INTO chat_conversations(user_id,title) VALUES (?,'Test') RETURNING id",
                UUID.class, owner.getId());
        String link = "INSERT INTO conversation_documents(conversation_id,document_id,user_id) VALUES (?,?,?)";
        reject("23503", link, chat, other.getId(), owner.getId());
        reject("23503", link, chat, other.getId(), other.getUser().getId());
        jdbc.update(link, chat, own.getId(), owner.getId());
        String message = "INSERT INTO chat_messages(conversation_id,ordinal,speaker,content) VALUES (?,0,'USER','Test')";
        jdbc.update(message, chat);
        reject("23505", message, chat);
        jdbc.update("DELETE FROM chat_conversations WHERE id=?", chat);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chat_messages WHERE conversation_id=?",
                Integer.class, chat)).isZero();
        assertThat(documents.findByIdAndUserId(own.getId(), owner.getId())).isPresent();
    }
}
