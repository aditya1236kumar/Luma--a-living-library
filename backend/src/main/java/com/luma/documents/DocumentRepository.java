package com.luma.documents;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface DocumentRepository extends EntityStore<Document> {
    Optional<Document> findByIdAndUserId(UUID id, UUID userId);
    Slice<Document> findByUserIdOrderByCreatedAtDescIdAsc(UUID userId, Pageable page);
}
