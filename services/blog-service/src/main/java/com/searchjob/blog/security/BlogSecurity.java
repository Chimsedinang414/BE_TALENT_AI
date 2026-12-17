package com.searchjob.blog.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.blog.controller.dto.BlogErrorResponse;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
class BlogSecurity {
    @Bean
    SecurityFilterChain webSecurity(HttpSecurity http, ObjectMapper mapper, @Value("${jwt.secret}") String secret)
            throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(mapper, response, 401, "UNAUTHORIZED", "Authentication required."))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(mapper, response, 403, "FORBIDDEN", "Admin role required.")))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/blog/**", "/health", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/v1/blog/**", "/health", "/actuator/health").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/admin/blog/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(new AccessTokenFilter(secret, mapper), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void writeError(ObjectMapper mapper, HttpServletResponse response, int status,
            String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (status == 401) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        mapper.writeValue(response.getOutputStream(), BlogErrorResponse.error(code, message));
    }

    private static class AccessTokenFilter extends OncePerRequestFilter {
        private final JwtParser parser;
        private final ObjectMapper mapper;

        AccessTokenFilter(String secret, ObjectMapper mapper) {
            if (secret.isBlank()) {
                throw new IllegalArgumentException("JWT_SECRET must not be blank");
            }
            byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
            try {
                byte[] decoded = Decoders.BASE64.decode(secret);
                if (decoded.length >= 32) {
                    bytes = decoded;
                }
            } catch (RuntimeException ignored) {
                // auth-service also accepts a raw UTF-8 signing secret.
            }
            parser = Jwts.parser()
                    .verifyWith(Keys.hmacShaKeyFor(bytes.length < 32 ? Arrays.copyOf(bytes, 32) : bytes))
                    .build();
            this.mapper = mapper;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null) {
                try {
                    if (!header.regionMatches(true, 0, "Bearer ", 0, 7)) {
                        throw new JwtException("Unsupported authorization scheme");
                    }
                    var claims = parser.parseSignedClaims(header.substring(7).strip()).getPayload();
                    if (claims.getExpiration() == null || claims.getSubject() == null
                            || !(claims.get("roles") instanceof Collection<?> roles) || roles.isEmpty()
                            || roles.stream().anyMatch(role -> !(role instanceof String text) || text.isBlank())) {
                        throw new JwtException("An access token with expiration and roles is required");
                    }
                    var authorities = roles.stream().map(String.class::cast)
                            .map(role -> role.strip().toUpperCase(Locale.ROOT))
                            .map(role -> new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role))
                            .toList();
                    String userId = UUID.fromString(claims.getSubject()).toString();
                    var context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, authorities));
                    SecurityContextHolder.setContext(context);
                } catch (ExpiredJwtException exception) {
                    writeError(mapper, response, 401, "SESSION_EXPIRED", "Access token expired.");
                    return;
                } catch (JwtException | IllegalArgumentException exception) {
                    writeError(mapper, response, 401, "UNAUTHORIZED", "Invalid access token.");
                    return;
                }
            }
            chain.doFilter(request, response);
        }
    }
}
