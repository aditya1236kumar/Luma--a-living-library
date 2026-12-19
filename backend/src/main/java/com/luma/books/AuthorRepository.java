package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface AuthorRepository extends EntityStore<Author> {
    Optional<Author> findById(UUID id);
    @Query("select a from Author a order by lower(a.name), a.id")
    Slice<Author> browse(Pageable page);
}
