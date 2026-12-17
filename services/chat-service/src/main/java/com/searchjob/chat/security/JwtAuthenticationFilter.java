package com.searchjob.chat.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.adapter.in.web.ErrorResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Stateless JWT filter + Correlation-ID MDC binding compatible with auth-service signing keys.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String CORRELATION_HEADER = "X-Correlation-ID";
    public static final String CORRELATION_MDC_KEY = "correlationId";

    private final JwtParser jwtParser;
    private final ObjectMapper mapper;

    public JwtAuthenticationFilter(@Value("${jwt.secret}") String secret, ObjectMapper mapper) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT_SECRET must not be blank");
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(secret);
            if (bytes.length < 32) {
                bytes = secret.getBytes(StandardCharsets.UTF_8);
            }
        } catch (RuntimeException ex) {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        SecretKey key = Keys.hmacShaKeyFor(bytes.length < 32 ? Arrays.copyOf(bytes, 32) : bytes);
        this.jwtParser = Jwts.parser().verifyWith(key).build();
        this.mapper = mapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String correlationId = resolveCorrelationId(request);
        MDC.put(CORRELATION_MDC_KEY, correlationId);
        response.setHeader(CORRELATION_HEADER, correlationId);

        try {
            String header = request.getHeader("Authorization");
            if (header != null && !header.isBlank()) {
                if (!header.startsWith("Bearer ")) {
                    writeAuthError(response, "UNAUTHORIZED", "Access token không hợp lệ");
                    return;
                }
                try {
                    Claims claims = parseToken(header.substring(7).trim());
                    String userId = claims.getSubject();
                    if (userId == null || userId.isBlank()) {
                        writeAuthError(response, "UNAUTHORIZED", "Access token thiếu thông tin định danh");
                        return;
                    }
                    List<GrantedAuthority> authorities = extractAuthorities(claims);
                    Set<String> normalizedRoles = extractRoleNames(authorities);
                    ChatPrincipal principal = new ChatPrincipal(userId, normalizedRoles);
                    var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                } catch (ExpiredJwtException expired) {
                    SecurityContextHolder.clearContext();
                    writeAuthError(response, "SESSION_EXPIRED", "Phiên đăng nhập đã hết hạn");
                    return;
                } catch (JwtException | IllegalArgumentException invalid) {
                    SecurityContextHolder.clearContext();
                    writeAuthError(response, "UNAUTHORIZED", "Access token không hợp lệ");
                    return;
                }
            }
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CORRELATION_MDC_KEY);
        }
    }

    public Claims parseToken(String token) {
        return jwtParser.parseSignedClaims(token).getPayload();
    }

    public List<GrantedAuthority> extractAuthorities(Claims claims) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (claims.get("roles") instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role != null) {
                    String upper = role.toString().trim().toUpperCase(Locale.ROOT);
                    String prefixed = upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
                    authorities.add(new SimpleGrantedAuthority(prefixed));
                }
            }
        }
        if (claims.get("permissions") instanceof Collection<?> permissions) {
            for (Object perm : permissions) {
                if (perm instanceof String permStr && !permStr.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority(permStr.trim()));
                }
            }
        }
        return List.copyOf(authorities);
    }

    private static Set<String> extractRoleNames(List<GrantedAuthority> authorities) {
        Set<String> roles = new LinkedHashSet<>();
        for (GrantedAuthority authority : authorities) {
            if (authority.getAuthority().startsWith("ROLE_")) {
                roles.add(authority.getAuthority());
            }
        }
        return Set.copyOf(roles);
    }

    private static String resolveCorrelationId(HttpServletRequest request) {
        String incoming = request.getHeader(CORRELATION_HEADER);
        return (incoming == null || incoming.isBlank()) ? UUID.randomUUID().toString() : incoming.trim();
    }

    private void writeAuthError(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(response.getOutputStream(), new ErrorResponse(code, message));
    }
}
