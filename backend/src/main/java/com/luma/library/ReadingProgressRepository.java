package com.luma.library;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;

public interface ReadingProgressRepository extends EntityStore<ReadingProgress> {
    Optional<ReadingProgress> findByUserIdAndBookId(UUID userId, UUID bookId);
    @EntityGraph(attributePaths = "book")
    Slice<ReadingProgress> findByUserIdAndStatusOrderByUpdatedAtDescIdAsc(
            UUID userId, ReadingProgress.Status status, Pageable page);
}
