package com.searchjob.auth.security.jwt;

import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtTokenProvider tokenProvider;
    private final UserPersistencePort userPort;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider, UserPersistencePort userPort) {
        this.tokenProvider = tokenProvider;
        this.userPort = userPort;
    }

    @Override
    protected void doFilterInternal(
        @NonNull HttpServletRequest request,
        @NonNull HttpServletResponse response,
        @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            String jwt = extractJwtFromRequest(request);

            if (StringUtils.hasText(jwt)) {
                Claims claims = tokenProvider.parseClaimsIfValid(jwt).orElse(null);
                if (claims != null) {
                    UUID userId = UUID.fromString(claims.getSubject());
                    User user = userPort.findById(userId).orElse(null);
                    Date issuedAt = claims.getIssuedAt();
                    Instant issuedAtInstant = issuedAt != null ? issuedAt.toInstant() : null;

                    if (user != null
                            && user.getStatus() == UserStatus.ACTIVE
                            && !user.isTokenRevoked(issuedAtInstant)) {
                        CustomUserDetails userDetails = CustomUserDetails.build(user);
                        UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                userDetails,
                                null,
                                userDetails.getAuthorities()
                            );
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }
                }
            }
        } catch (Exception ex) {
            log.error("Could not set user authentication in security context", ex);
        }

        filterChain.doFilter(request, response);
    }

    private String extractJwtFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
