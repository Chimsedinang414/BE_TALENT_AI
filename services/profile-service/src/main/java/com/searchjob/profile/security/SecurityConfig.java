package com.searchjob.profile.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(401);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write(
                                    "{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Authentication required\"}}");
                        })
                        .accessDeniedHandler((request, response, ex) -> {
                            response.setStatus(403);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write(
                                    "{\"error\":{\"code\":\"FORBIDDEN\",\"message\":\"Insufficient role to access this resource\"}}");
                        }))
                .authorizeHttpRequests(auth -> auth
                        // Public endpoints — no token required (chỉ health check và swagger docs)
                        .requestMatchers(
                                "/health",
                                "/ready",
                                "/actuator/health/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll()
                        // Xem chi tiết CV theo ID: Bắt buộc đăng nhập, chỉ cho phép Candidate, Recruiter và Admin
                        .requestMatchers(HttpMethod.GET, "/api/v1/cvs/*").hasAnyRole("CANDIDATE", "RECRUITER", "ADMIN")
                        // Candidate-only: profile, skills, education, experience, certificates, avatar, CV management
                        .requestMatchers(
                                "/api/v1/candidate/**",
                                "/api/v1/cvs",
                                "/api/v1/cvs/**"
                        ).hasRole("CANDIDATE")
                        // Deny everything else not explicitly matched
                        .anyRequest().denyAll())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
