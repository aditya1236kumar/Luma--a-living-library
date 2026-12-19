package com.luma.library;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface BookmarkRepository extends EntityStore<Bookmark> {
    Slice<Bookmark> findByUserIdAndEditionIdOrderByPageNumberAsc(
            UUID userId, UUID editionId, Pageable page);
}
