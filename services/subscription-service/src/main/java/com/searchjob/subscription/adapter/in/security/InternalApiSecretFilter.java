package com.searchjob.subscription.adapter.in.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Security filter that validates the X-Internal-Secret header for all /api/v1/internal/** paths.
 *
 * <p>[Fix C-04-sub] The original SecurityConfig had {@code .requestMatchers("/api/v1/internal/**").permitAll()}
 * but no verification of the internal shared secret. This filter enforces it at the HTTP layer,
 * before Spring Security's access rules.
 */
public class InternalApiSecretFilter extends OncePerRequestFilter {

    private static final String INTERNAL_PATH_PREFIX = "/api/v1/internal/";
    private static final String HEADER_NAME = "X-Internal-Secret";

    private final String expectedSecret;

    public InternalApiSecretFilter(String expectedSecret) {
        this.expectedSecret = expectedSecret;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri.startsWith(INTERNAL_PATH_PREFIX)) {
            String providedSecret = request.getHeader(HEADER_NAME);
            if (expectedSecret == null || expectedSecret.isBlank()
                    || !expectedSecret.equals(providedSecret)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(
                        "{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Invalid or missing X-Internal-Secret header\"}}");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
