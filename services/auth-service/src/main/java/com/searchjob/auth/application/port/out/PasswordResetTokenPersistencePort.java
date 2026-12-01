package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.PasswordResetToken;

import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for password reset OTP tokens. */
public interface PasswordResetTokenPersistencePort {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    PasswordResetToken save(PasswordResetToken token);

    void deleteAllByUserId(UUID userId);
}
