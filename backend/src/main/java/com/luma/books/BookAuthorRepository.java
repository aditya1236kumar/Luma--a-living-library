package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;

public interface BookAuthorRepository extends EntityStore<BookAuthor> {
    @EntityGraph(attributePaths = "author")
    List<BookAuthor> findByBookIdInOrderByBookIdAscCreditOrderAsc(Collection<UUID> bookIds);
}
