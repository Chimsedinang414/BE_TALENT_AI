package com.searchjob.auth.application.port.out;

import java.util.Collection;
import java.util.UUID;

/** Outbound port abstracting JWT access and refresh token generation and parsing. */
public interface TokenProviderPort {

    String generateAccessToken(
            UUID userId,
            String email,
            String displayName,
            Collection<String> roles,
            Collection<String> permissions
    );

    String generateRefreshToken(UUID userId);

    boolean validateToken(String token);

    String getJtiFromToken(String token);

    long getAccessTokenExpirationSeconds();

    long getRefreshTokenExpirationMs();
}
