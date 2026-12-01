package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.PasswordResetTokenJpaRepository;
import com.searchjob.auth.adapter.out.persistence.repository.UserJpaRepository;
import com.searchjob.auth.application.port.out.PasswordResetTokenPersistencePort;
import com.searchjob.auth.domain.model.PasswordResetToken;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** JPA adapter implementing {@link PasswordResetTokenPersistencePort}. */
@Component
public class PasswordResetTokenPersistenceAdapter implements PasswordResetTokenPersistencePort {

    private final PasswordResetTokenJpaRepository repository;
    private final UserJpaRepository userJpaRepository;
    private final AuthPersistenceMapper mapper;

    public PasswordResetTokenPersistenceAdapter(
            PasswordResetTokenJpaRepository repository,
            UserJpaRepository userJpaRepository,
            AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.userJpaRepository = userJpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<PasswordResetToken> findByTokenHash(String tokenHash) {
        return repository.findByTokenHash(tokenHash).map(mapper::toDomain);
    }

    @Override
    public PasswordResetToken save(PasswordResetToken token) {
        var userRef = userJpaRepository.getReferenceById(token.getUserId());
        return mapper.toDomain(repository.save(mapper.toEntity(token, userRef)));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        repository.deleteAllByUserId(userId);
    }
}
