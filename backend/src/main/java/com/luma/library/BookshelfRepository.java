package com.luma.library;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface BookshelfRepository extends EntityStore<Bookshelf> {
    Optional<Bookshelf> findByIdAndUserId(UUID id, UUID userId);
    Slice<Bookshelf> findByUserIdOrderByNameAscIdAsc(UUID userId, Pageable page);
}
