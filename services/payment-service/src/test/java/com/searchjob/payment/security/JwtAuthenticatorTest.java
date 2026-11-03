package com.searchjob.payment.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAuthenticatorTest {

    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    private JwtAuthenticator authenticator;

    @BeforeEach
    void setUp() {
        authenticator = new JwtAuthenticator(SECRET);
    }

    @Test
    @DisplayName("should authenticate valid JWT token and extract userId and roles")
    void should_authenticate_valid_jwt() {
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("roles", List.of("RECRUITER"))
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();

        Authentication auth = authenticator.authenticate(token);

        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isEqualTo(userId);
        assertThat(auth.getAuthorities()).anyMatch(a -> "ROLE_RECRUITER".equals(a.getAuthority()));
    }

    @Test
    @DisplayName("should throw JwtException when token is expired")
    void should_throw_when_token_expired() {
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("roles", List.of("RECRUITER"))
                .issuedAt(Date.from(Instant.now().minusSeconds(7200)))
                .expiration(Date.from(Instant.now().minusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("should throw JwtException when roles claim is missing")
    void should_throw_when_roles_missing() {
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(JwtException.class);
    }
}

