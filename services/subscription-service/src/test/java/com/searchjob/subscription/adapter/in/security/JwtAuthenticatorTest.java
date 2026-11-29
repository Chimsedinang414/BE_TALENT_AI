package com.searchjob.subscription.adapter.in.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAuthenticatorTest {

    private static final String SECRET_BASE64 = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    private JwtAuthenticator authenticator;
    private SecretKey key;

    @BeforeEach
    void setUp() {
        authenticator = new JwtAuthenticator(SECRET_BASE64);
        key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET_BASE64));
    }

    @Test
    @DisplayName("should authenticate valid JWT and return Authentication with roles")
    void should_authenticate_valid_jwt() {
        UUID userId = UUID.randomUUID();
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("roles", List.of("recruiter"))
                .expiration(new Date(System.currentTimeMillis() + 3600_000))
                .signWith(key)
                .compact();

        Authentication auth = authenticator.authenticate(token);

        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isEqualTo(userId);
        assertThat(auth.getAuthorities()).extracting("authority").contains("ROLE_RECRUITER");
    }

    @Test
    @DisplayName("should reject expired token")
    void should_reject_expired_jwt() {
        UUID userId = UUID.randomUUID();
        String expiredToken = Jwts.builder()
                .subject(userId.toString())
                .claim("roles", List.of("recruiter"))
                .expiration(new Date(System.currentTimeMillis() - 1000))
                .signWith(key)
                .compact();

        assertThatThrownBy(() -> authenticator.authenticate(expiredToken))
                .isInstanceOf(JwtException.class);
    }
}

