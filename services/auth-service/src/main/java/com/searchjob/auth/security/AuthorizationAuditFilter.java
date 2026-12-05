package com.searchjob.auth.security;

import com.searchjob.auth.security.userdetails.CustomUserDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/** Records every auth-service HTTP authorization outcome without logging credentials or request bodies. */
@Component
public class AuthorizationAuditFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationAuditFilter.class);

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        try {
            filterChain.doFilter(request, response);
        } finally {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            UUID actorId = authentication != null && authentication.getPrincipal() instanceof CustomUserDetails user
                    ? user.getId()
                    : null;
            int status = response.getStatus();
            String outcome = status == HttpServletResponse.SC_UNAUTHORIZED
                    || status == HttpServletResponse.SC_FORBIDDEN
                    ? "DENY"
                    : status < HttpServletResponse.SC_BAD_REQUEST ? "ALLOW" : "ERROR";
            log.info("[AuthorizationAudit] actorId={} method={} path={} status={} outcome={}",
                    actorId, request.getMethod(), request.getRequestURI(), status, outcome);
        }
    }
}
