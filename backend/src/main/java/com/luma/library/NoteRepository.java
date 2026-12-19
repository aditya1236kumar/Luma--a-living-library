package com.luma.library;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface NoteRepository extends EntityStore<Note> {
    Slice<Note> findByUserIdAndBookIdOrderByUpdatedAtDescIdAsc(UUID userId, UUID bookId, Pageable page);
}
