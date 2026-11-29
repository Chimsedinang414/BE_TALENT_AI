package com.searchjob.auth.domain.model;

/** Pure domain value object representing an issued access and refresh JWT pair. */
public record TokenPair(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInSeconds
) {
    public TokenPair(String accessToken, String refreshToken, long expiresInSeconds) {
        this(accessToken, refreshToken, "Bearer", expiresInSeconds);
    }
}
