package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.User;

import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for user accounts. */
public interface UserPersistencePort {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findById(UUID id);

    User save(User user);
}
