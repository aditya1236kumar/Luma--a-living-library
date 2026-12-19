package com.luma.auth;

import com.luma.common.EntityStore;
import java.util.Optional;

public interface RoleRepository extends EntityStore<Role> {
    java.util.List<Role> findAllByOrderByNameAsc();
    Optional<Role> findByName(String name);
}
