package com.luma.common;

import java.util.UUID;

import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

// Each feature declares its own reads. Private records have no unrestricted findAll().
@NoRepositoryBean
public interface EntityStore<T extends AuditedEntity> extends Repository<T, UUID> {
    <S extends T> S save(S entity);
    void delete(T entity);
}
