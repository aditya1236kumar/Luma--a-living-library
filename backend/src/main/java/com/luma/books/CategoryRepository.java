package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends EntityStore<Category> {
    @Query("select c from Category c where lower(trim(c.name)) = lower(trim(:name))")
    Optional<Category> findByNameIgnoreCase(String name);
}
