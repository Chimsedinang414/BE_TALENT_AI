package com.searchjob.application.infrastructure.configuration.security;

import com.searchjob.application.interfaceadapter.controller.rest.ApiErrors;
import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtParser jwtParser;

    private final ObjectMapper mapper;
    public JwtAuthenticationFilter(@Value("${jwt.secret}") String secret, ObjectMapper mapper) {
        if (secret == null || secret.isBlank()) throw new IllegalArgumentException("JWT_SECRET is required");
        byte[] bytes;
        try { bytes = Decoders.BASE64.decode(secret); if (bytes.length < 32) bytes = secret.getBytes(StandardCharsets.UTF_8); }
        catch (RuntimeException e) { bytes = secret.getBytes(StandardCharsets.UTF_8); }
        // Keep compatibility with Auth's existing signing-key derivation and cache thread-safe parser (C5).
        SecretKey key = Keys.hmacShaKeyFor(bytes.length < 32 ? Arrays.copyOf(bytes, 32) : bytes);
        this.jwtParser = Jwts.parser().verifyWith(key).build();
        this.mapper = mapper;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization != null) {
            try {
                if (!authorization.startsWith("Bearer ")) throw new JwtException("Bearer required");
                Claims c = jwtParser.parseSignedClaims(authorization.substring(7)).getPayload();
                if (c.getSubject() == null || c.getExpiration() == null || !(c.get("roles") instanceof Collection<?> roles)
                        || roles.isEmpty() || roles.stream().anyMatch(r -> !(r instanceof String))
                        || !(c.get("permissions") instanceof Collection<?> permissions)
                        || permissions.stream().anyMatch(p -> !(p instanceof String))) throw new JwtException("Access token required");
                UUID user = UUID.fromString(c.getSubject());
                if (!user.toString().equalsIgnoreCase(c.getSubject())) throw new JwtException("Invalid subject");
                var authorities = new ArrayList<>(roles.stream().map(Object::toString)
                        .map(r -> r.toUpperCase(Locale.ROOT)).map(r -> r.startsWith("ROLE_") ? r : "ROLE_" + r)
                        .map(SimpleGrantedAuthority::new).toList());
                permissions.stream().map(Object::toString).map(SimpleGrantedAuthority::new).forEach(authorities::add);
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, authorities));
                SecurityContextHolder.setContext(context);
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
                write(response, 401, e instanceof ExpiredJwtException ? "SESSION_EXPIRED" : "INVALID_TOKEN", "Invalid or expired access token");
                return;
            }
        }
        chain.doFilter(request, response);
    }
    public void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status); response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(), ApiErrors.body(code, message));
    }
}
