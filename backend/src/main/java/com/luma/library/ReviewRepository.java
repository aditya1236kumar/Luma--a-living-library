package com.luma.library;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ReviewRepository extends EntityStore<Review> {
    Optional<Review> findByUserIdAndBookId(UUID userId, UUID bookId);
    Slice<Review> findByBookIdOrderByCreatedAtDescIdAsc(UUID bookId, Pageable page);
}
