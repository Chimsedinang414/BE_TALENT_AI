package com.searchjob.profile.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Shared token verification for HTTP and internal gRPC requests. */
@Component
public class JwtClaimsVerifier {
    private final JwtParser jwtParser;

    public JwtClaimsVerifier(@Value("${jwt.secret}") String secret) {
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(secret);
            if (bytes.length < 32) bytes = secret.getBytes(StandardCharsets.UTF_8);
        } catch (RuntimeException ex) {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        SecretKey key = Keys.hmacShaKeyFor(bytes.length < 32 ? Arrays.copyOf(bytes, 32) : bytes);
        this.jwtParser = Jwts.parser().verifyWith(key).build();
    }

    public Claims verify(String bearer) {
        if (bearer == null || !bearer.startsWith("Bearer ")) throw new IllegalArgumentException("Bearer token required");
        return jwtParser.parseSignedClaims(bearer.substring(7)).getPayload();
    }
}
