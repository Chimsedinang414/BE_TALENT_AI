package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.RefreshTokenJpaRepository;
import com.searchjob.auth.adapter.out.persistence.repository.UserJpaRepository;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.domain.model.RefreshToken;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** JPA adapter implementing {@link RefreshTokenPersistencePort}. */
@Component
public class RefreshTokenPersistenceAdapter implements RefreshTokenPersistencePort {

    private final RefreshTokenJpaRepository repository;
    private final UserJpaRepository userJpaRepository;
    private final AuthPersistenceMapper mapper;

    public RefreshTokenPersistenceAdapter(
            RefreshTokenJpaRepository repository,
            UserJpaRepository userJpaRepository,
            AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.userJpaRepository = userJpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        return repository.findByTokenHash(tokenHash).map(mapper::toDomain);
    }

    @Override
    public RefreshToken save(RefreshToken refreshToken) {
        var userRef = userJpaRepository.getReferenceById(refreshToken.getUserId());
        return mapper.toDomain(repository.save(mapper.toEntity(refreshToken, userRef)));
    }

    @Override
    public void revokeAllByUserId(UUID userId) {
        repository.revokeAllByUserId(userId, Instant.now());
    }
}
