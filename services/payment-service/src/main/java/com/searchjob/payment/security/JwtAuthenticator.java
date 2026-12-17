package com.searchjob.payment.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;

@Component
public class JwtAuthenticator {

    private final JwtParser jwtParser;

    public JwtAuthenticator(@Value("${jwt.secret}") String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT secret must not be blank");
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(secret);
            if (bytes.length < 32) {
                bytes = secret.getBytes(StandardCharsets.UTF_8);
            }
        } catch (RuntimeException exception) {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        SecretKey key = Keys.hmacShaKeyFor(bytes.length < 32 ? Arrays.copyOf(bytes, 32) : bytes);
        this.jwtParser = Jwts.parser().verifyWith(key).build();
    }

    public Authentication authenticate(String token) {
        Claims claims = jwtParser.parseSignedClaims(token).getPayload();
        if (claims.getSubject() == null || claims.getExpiration() == null
                || !(claims.get("roles") instanceof Collection<?> roles)
                || roles.isEmpty() || roles.stream().anyMatch(role -> !(role instanceof String))) {
            throw new JwtException("An access token with expiration and roles is required");
        }
        UUID userId = UUID.fromString(claims.getSubject());
        // Parse roles into ROLE_* authorities (existing behavior)
        var authorities = new java.util.ArrayList<>(roles.stream().map(Object::toString)
                .map(role -> role.toUpperCase(Locale.ROOT))
                .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                .map(SimpleGrantedAuthority::new).toList());
        // Parse permissions claim into authorities for hasAuthority() checks
        if (claims.get("permissions") instanceof Collection<?> permissions) {
            if (permissions.stream().anyMatch(p -> !(p instanceof String))) {
                throw new JwtException("Invalid permissions claim in access token");
            }
            permissions.stream().map(Object::toString)
                    .map(SimpleGrantedAuthority::new).forEach(authorities::add);
        }
        var authentication = new UsernamePasswordAuthenticationToken(userId, null, authorities);
        String email = claims.get("email", String.class);
        if (email != null && !email.isBlank()) {
            authentication.setDetails(email.trim());
        }
        return authentication;
    }
}

