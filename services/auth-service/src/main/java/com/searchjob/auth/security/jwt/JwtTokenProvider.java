package com.searchjob.auth.security.jwt;

import com.searchjob.auth.domain.service.TokenHashUtils;
import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final SecretKey key;
    private final JwtParser jwtParser;
    private final long accessTokenExpirationMs;
    private final long refreshTokenExpirationMs;

    public JwtTokenProvider(
        @Value("${jwt.secret}") String secret,
        @Value("${jwt.access-token-expiration-ms:900000}") long accessTokenExpirationMs,
        @Value("${jwt.refresh-token-expiration-ms:604800000}") long refreshTokenExpirationMs
    ) {
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(secret);
            if (keyBytes.length < 32) {
                keyBytes = secret.getBytes(StandardCharsets.UTF_8);
            }
        } catch (IllegalArgumentException | DecodingException e) {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        }

        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }

        this.key = Keys.hmacShaKeyFor(keyBytes);
        // Thread-safe reusable parser (A1 / C5) avoids rebuilding Jwts.parser() per request.
        this.jwtParser = Jwts.parser().verifyWith(this.key).build();
        this.accessTokenExpirationMs = accessTokenExpirationMs;
        this.refreshTokenExpirationMs = refreshTokenExpirationMs;
    }

    public String generateAccessToken(
        UUID userId,
        String email,
        String displayName,
        Collection<String> roles,
        Collection<String> permissions
    ) {
        return generateAccessToken(userId, email, displayName, null, roles, permissions);
    }

    public String generateAccessToken(
        UUID userId,
        String email,
        String displayName,
        String avatarUrl,
        Collection<String> roles,
        Collection<String> permissions
    ) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + accessTokenExpirationMs);

        String jti = UUID.randomUUID().toString();

        Map<String, Object> claims = new HashMap<>();
        claims.put("jti", jti);
        claims.put("email", email);
        claims.put("displayName", displayName);
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            claims.put("avatarUrl", avatarUrl);
        }
        claims.put("roles", new ArrayList<>(roles));
        claims.put("permissions", new ArrayList<>(permissions));

        return Jwts.builder()
            .claims(claims)
            .id(jti)
            .subject(userId.toString())
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(key)
            .compact();
    }

    public String generateRefreshToken(UUID userId) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + refreshTokenExpirationMs);

        return Jwts.builder()
            .subject(userId.toString())
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(key)
            .compact();
    }

    /**
     * Validate signature/expiration and return Claims in a single HMAC pass (A1).
     */
    public Optional<Claims> parseClaimsIfValid(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(jwtParser.parseSignedClaims(token).getPayload());
        } catch (io.jsonwebtoken.security.SecurityException | MalformedJwtException e) {
            log.warn("Invalid JWT signature or format: {}", e.getMessage());
        } catch (ExpiredJwtException e) {
            log.warn("Expired JWT token: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.warn("Unsupported JWT token: {}", e.getMessage());
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Invalid JWT token: {}", e.getMessage());
        }
        return Optional.empty();
    }

    public boolean validateToken(String token) {
        return parseClaimsIfValid(token).isPresent();
    }

    public Claims getClaimsFromToken(String token) {
        return jwtParser
            .parseSignedClaims(token)
            .getPayload();
    }

    public UUID getUserIdFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return UUID.fromString(claims.getSubject());
    }

    public long getAccessTokenExpirationSeconds() {
        return accessTokenExpirationMs / 1000;
    }

    public long getRefreshTokenExpirationMs() {
        return refreshTokenExpirationMs;
    }

    public long getAccessTokenExpirationMs() {
        return accessTokenExpirationMs;
    }

    /**
     * Extract JTI (JWT ID) claim from an access token.
     * Used by logout flow to blacklist the specific token.
     */
    public String getJtiFromToken(String token) {
        Claims claims = getClaimsFromToken(token);
        return claims.getId();
    }

    public static String hashToken(String token) {
        return TokenHashUtils.sha256Hex(token);
    }
}
