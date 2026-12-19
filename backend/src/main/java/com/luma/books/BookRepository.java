package com.luma.books;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface BookRepository extends EntityStore<Book> {
    Optional<Book> findById(UUID id);
    Optional<Book> findByProviderAndExternalId(String provider, String externalId);
    @Query("select b from Book b order by lower(b.title), b.id")
    Slice<Book> browse(Pageable page);
}
