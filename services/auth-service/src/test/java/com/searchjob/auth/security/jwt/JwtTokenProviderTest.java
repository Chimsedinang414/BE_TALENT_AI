package com.searchjob.auth.security.jwt;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    private JwtTokenProvider jwtTokenProvider;
    private final String secret = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider(secret, 900000, 604800000);
    }

    @Test
    @DisplayName("Should generate a valid access token and parse claims correctly")
    void should_generate_and_validate_access_token() {
        // Arrange
        UUID userId = UUID.randomUUID();
        String email = "candidate@example.com";
        String displayName = "John Doe";
        Set<String> roles = Set.of("CANDIDATE");
        Set<String> permissions = Set.of("job_post:read", "application:create");

        // Act
        String token = jwtTokenProvider.generateAccessToken(userId, email, displayName, roles, permissions);

        // Assert
        assertThat(token).isNotBlank();
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();

        Claims claims = jwtTokenProvider.getClaimsFromToken(token);
        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.get("email")).isEqualTo(email);
        assertThat(claims.get("displayName")).isEqualTo(displayName);

        @SuppressWarnings("unchecked")
        List<String> parsedRoles = claims.get("roles", List.class);
        assertThat(parsedRoles).containsExactly("CANDIDATE");

        UUID extractedUserId = jwtTokenProvider.getUserIdFromToken(token);
        assertThat(extractedUserId).isEqualTo(userId);

        String jti = jwtTokenProvider.getJtiFromToken(token);
        assertThat(jti).isNotBlank();
        assertThat(claims.getId()).isEqualTo(jti);
    }

    @Test
    @DisplayName("Should generate a valid refresh token")
    void should_generate_valid_refresh_token() {
        UUID userId = UUID.randomUUID();

        String refreshToken = jwtTokenProvider.generateRefreshToken(userId);

        assertThat(refreshToken).isNotBlank();
        assertThat(jwtTokenProvider.validateToken(refreshToken)).isTrue();
        assertThat(jwtTokenProvider.getUserIdFromToken(refreshToken)).isEqualTo(userId);
    }

    @Test
    @DisplayName("Should hash token consistently with SHA-256")
    void should_hash_token_consistently() {
        String token = "sample_raw_token_xyz_123";

        String hash1 = JwtTokenProvider.hashToken(token);
        String hash2 = JwtTokenProvider.hashToken(token);

        assertThat(hash1).isNotNull();
        assertThat(hash1).isEqualTo(hash2);
        assertThat(hash1).hasSize(64); // SHA-256 produces 64-char hex string
    }

    @Test
    @DisplayName("Should include avatarUrl claim when non-blank and omit when blank")
    void should_include_avatar_url_claim_when_present() {
        UUID userId = UUID.randomUUID();
        String withAvatar = jwtTokenProvider.generateAccessToken(
                userId, "a@b.com", "Alice", "https://cdn.example.com/a.png", Set.of("CANDIDATE"), Set.of());
        Claims claimsWithAvatar = jwtTokenProvider.getClaimsFromToken(withAvatar);
        assertThat(claimsWithAvatar.get("avatarUrl")).isEqualTo("https://cdn.example.com/a.png");

        String withoutAvatar = jwtTokenProvider.generateAccessToken(
                userId, "a@b.com", "Alice", "   ", Set.of("CANDIDATE"), Set.of());
        Claims claimsWithoutAvatar = jwtTokenProvider.getClaimsFromToken(withoutAvatar);
        assertThat(claimsWithoutAvatar.containsKey("avatarUrl")).isFalse();
    }

    @Test
    @DisplayName("Should validate and parse claims in a single pass and return empty for invalid tokens (A1)")
    void should_parse_claims_if_valid_in_single_pass() {
        UUID userId = UUID.randomUUID();
        String validToken = jwtTokenProvider.generateAccessToken(
                userId, "single@example.com", "Single Pass", Set.of("CANDIDATE"), Set.of());

        assertThat(jwtTokenProvider.parseClaimsIfValid(validToken))
                .isPresent()
                .get()
                .extracting(Claims::getSubject)
                .isEqualTo(userId.toString());

        assertThat(jwtTokenProvider.parseClaimsIfValid(validToken + "tampered")).isEmpty();
        assertThat(jwtTokenProvider.parseClaimsIfValid("not.a.jwt")).isEmpty();
        assertThat(jwtTokenProvider.parseClaimsIfValid("")).isEmpty();
        assertThat(jwtTokenProvider.parseClaimsIfValid(null)).isEmpty();
    }
}
