package com.luma.library;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;

public interface BookshelfItemRepository extends EntityStore<BookshelfItem> {
    @EntityGraph(attributePaths = "book")
    Slice<BookshelfItem> findByBookshelfIdAndBookshelfUserIdOrderByCreatedAtDescIdAsc(
            UUID bookshelfId, UUID userId, Pageable page);
}
