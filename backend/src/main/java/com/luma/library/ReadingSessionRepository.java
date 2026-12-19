package com.luma.library;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ReadingSessionRepository extends EntityStore<ReadingSession> {
    Slice<ReadingSession> findByProgressIdAndProgressUserIdOrderByStartedAtDesc(
            UUID progressId, UUID userId, Pageable page);
}
