package com.luma.users;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends EntityStore<User> {
    Optional<User> findById(UUID id);
    Optional<User> findByGoogleSubject(String subject);
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(String email);
}
