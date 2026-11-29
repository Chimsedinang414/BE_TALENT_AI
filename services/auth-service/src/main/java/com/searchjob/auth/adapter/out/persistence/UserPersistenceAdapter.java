package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.UserJpaRepository;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.User;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** JPA adapter implementing {@link UserPersistencePort}. */
@Component
public class UserPersistenceAdapter implements UserPersistencePort {

    private final UserJpaRepository repository;
    private final AuthPersistenceMapper mapper;

    public UserPersistenceAdapter(UserJpaRepository repository, AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return repository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    public boolean existsByEmail(String email) {
        return repository.existsByEmail(email);
    }

    @Override
    public Optional<User> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public User save(User user) {
        return mapper.toDomain(repository.save(mapper.toEntity(user)));
    }
}
