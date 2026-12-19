package com.luma.library;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.luma.books.Book;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReadingService {
    private final ReadingProgressRepository progress;
    private final ReadingSessionRepository sessions;

    public ReadingService(ReadingProgressRepository progress, ReadingSessionRepository sessions) {
        this.progress = progress;
        this.sessions = sessions;
    }

    public record ShelfEntry(UUID bookId, String title, int percent, long version) {}

    @Transactional(readOnly = true)
    public Slice<ShelfEntry> shelf(UUID userId, ReadingProgress.Status status, int page, int size) {
        if (size < 1 || size > 100 || page < 0) {
            throw new IllegalArgumentException("Expected a nonnegative page and a size from 1 to 100");
        }
        return progress.findByUserIdAndStatusOrderByUpdatedAtDescIdAsc(userId, status, PageRequest.of(page, size))
                .map(row -> {
                    Book book = row.getBook();
                    return new ShelfEntry(book.getId(), book.getTitle(), row.getPercent(), row.getVersion());
                });
    }

    @Transactional
    public void recordSession(UUID userId, UUID bookId, long expectedVersion,
                              Instant start, Instant end, int percent) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new IllegalArgumentException("A reading session must have a positive duration");
        }
        ReadingProgress row = progress.findByUserIdAndBookId(userId, bookId)
                .orElseThrow(() -> new NoSuchElementException("Reading record not found"));
        if (row.getVersion() != expectedVersion) {
            throw new OptimisticLockingFailureException("Reading progress has changed");
        }
        row.moveTo(percent == 100 ? ReadingProgress.Status.FINISHED : ReadingProgress.Status.READING, percent);
        sessions.save(new ReadingSession(row, start, end));
    }
}
