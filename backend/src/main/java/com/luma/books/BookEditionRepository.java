package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;

public interface BookEditionRepository extends EntityStore<BookEdition> {
    @EntityGraph(attributePaths = "book")
    Optional<BookEdition> findByIsbn(String isbn);
}
