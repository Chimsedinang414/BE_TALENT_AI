package com.searchjob.auth.application.port.out;

import java.time.Instant;
import java.util.UUID;

/** Outbound port for publishing JWT revocation entries (e.g. Redis token blacklist). */
public interface TokenRevocationPort {

    void blacklistToken(String jti, long ttlSeconds);

    void blacklistUser(UUID userId, long ttlSeconds);

    default void revokeUserTokensAfter(UUID userId, Instant validAfter, long ttlSeconds) {
        blacklistUser(userId, ttlSeconds);
    }
}
