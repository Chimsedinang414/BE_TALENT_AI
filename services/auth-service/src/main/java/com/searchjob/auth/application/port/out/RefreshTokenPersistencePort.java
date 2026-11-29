package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.RefreshToken;

import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for refresh token storage and revocation. */
public interface RefreshTokenPersistencePort {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    RefreshToken save(RefreshToken refreshToken);

    void revokeAllByUserId(UUID userId);
}
