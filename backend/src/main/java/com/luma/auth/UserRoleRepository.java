package com.luma.auth;

import com.luma.common.EntityStore;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;

public interface UserRoleRepository extends EntityStore<UserRole> {
    @EntityGraph(attributePaths = "role")
    List<UserRole> findByUserId(UUID userId);
}
