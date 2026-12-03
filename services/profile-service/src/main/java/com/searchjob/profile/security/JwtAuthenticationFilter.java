package com.searchjob.profile.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collection;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtClaimsVerifier verifier;

    public JwtAuthenticationFilter(JwtClaimsVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = verifier.verify(header);
                Object rolesClaim = claims.get("roles");
                var authorities = new java.util.ArrayList<SimpleGrantedAuthority>();
                if (rolesClaim instanceof Collection<?> roles) {
                    roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                            .forEach(authorities::add);
                }
                // Parse permissions claim into authorities for hasAuthority() checks
                if (claims.get("permissions") instanceof Collection<?> permissions) {
                    permissions.stream().filter(p -> p instanceof String)
                            .map(Object::toString).map(SimpleGrantedAuthority::new)
                            .forEach(authorities::add);
                }
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        new ProfilePrincipal(claims.getSubject(), claims, header), null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (RuntimeException ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
