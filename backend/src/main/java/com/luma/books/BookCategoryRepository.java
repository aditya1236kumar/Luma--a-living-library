package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;

public interface BookCategoryRepository extends EntityStore<BookCategory> {
    @EntityGraph(attributePaths = "category")
    List<BookCategory> findByBookIdIn(Collection<UUID> bookIds);
}
