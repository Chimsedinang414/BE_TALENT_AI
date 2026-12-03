package com.searchjob.auth.adapter.out.security;

import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.UUID;

/** JWT adapter implementing {@link TokenProviderPort} via {@link JwtTokenProvider}. */
@Component
public class JwtTokenAdapter implements TokenProviderPort {

    private final JwtTokenProvider jwtTokenProvider;

    public JwtTokenAdapter(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    public String generateAccessToken(
            UUID userId,
            String email,
            String displayName,
            Collection<String> roles,
            Collection<String> permissions) {
        return jwtTokenProvider.generateAccessToken(userId, email, displayName, roles, permissions);
    }

    @Override
    public String generateAccessToken(
            UUID userId,
            String email,
            String displayName,
            String avatarUrl,
            Collection<String> roles,
            Collection<String> permissions) {
        return jwtTokenProvider.generateAccessToken(userId, email, displayName, avatarUrl, roles, permissions);
    }

    @Override
    public String generateRefreshToken(UUID userId) {
        return jwtTokenProvider.generateRefreshToken(userId);
    }

    @Override
    public boolean validateToken(String token) {
        return jwtTokenProvider.validateToken(token);
    }

    @Override
    public String getJtiFromToken(String token) {
        return jwtTokenProvider.getJtiFromToken(token);
    }

    @Override
    public long getAccessTokenExpirationSeconds() {
        return jwtTokenProvider.getAccessTokenExpirationSeconds();
    }

    @Override
    public long getRefreshTokenExpirationMs() {
        return jwtTokenProvider.getRefreshTokenExpirationMs();
    }
}
