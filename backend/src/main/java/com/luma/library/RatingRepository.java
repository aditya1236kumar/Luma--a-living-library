package com.luma.library;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;

public interface RatingRepository extends EntityStore<Rating> {
    Optional<Rating> findByUserIdAndBookId(UUID userId, UUID bookId);
}
