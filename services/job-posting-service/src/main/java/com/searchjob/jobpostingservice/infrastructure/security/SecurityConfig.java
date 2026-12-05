package com.searchjob.jobpostingservice.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.access.expression.WebExpressionAuthorizationManager;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticator authenticator) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                SecurityErrorWriter.write(response, 401, "UNAUTHORIZED", "Authentication required"))
                        .accessDeniedHandler((request, response, exception) ->
                                SecurityErrorWriter.write(response, 403, "FORBIDDEN", "Insufficient permissions")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/internal/report-jobs/**").permitAll()
                        .requestMatchers("/api/v1/admin/job-categories", "/api/v1/admin/job-categories/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/jobs", "/api/v1/admin/jobs/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/health", "/ready", "/api/v1/jobs", "/api/v1/jobs/*",
                                "/api/v1/jobs/categories",
                                "/api/v1/job-categories", "/api/v1/skills", "/api/v1/skills/*", "/api/v1/job-locations").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/skills").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/skills/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/skills/*").hasRole("ADMIN")
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/saved-jobs").hasRole("CANDIDATE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruiter/jobs")
                        .access(new WebExpressionAuthorizationManager(
                                "hasRole('RECRUITER') and (hasAuthority('job_post:create') or hasAuthority('job_post:*'))"))
                        .requestMatchers(HttpMethod.GET, "/api/v1/recruiter/jobs", "/api/v1/recruiter/jobs/*")
                        .access(recruiter("read"))
                        .requestMatchers(HttpMethod.PUT, "/api/v1/recruiter/jobs/*").access(recruiter("update"))
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruiter/jobs/*/hot").access(recruiter("update"))
                        .requestMatchers(HttpMethod.GET, "/api/v1/recruiter/jobs/*/hot").access(recruiter("read"))
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/recruiter/jobs/*").access(recruiter("delete"))
                        .requestMatchers(HttpMethod.POST, "/api/v1/recruiter/jobs/*/publish", "/api/v1/recruiter/jobs/*/pause",
                                "/api/v1/recruiter/jobs/*/resume", "/api/v1/recruiter/jobs/*/close").access(recruiter("update"))
                        .anyRequest().denyAll())
                .addFilterBefore(new JwtAuthenticationFilter(authenticator), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
    private static WebExpressionAuthorizationManager recruiter(String action) {
        return new WebExpressionAuthorizationManager("hasRole('RECRUITER') and (hasAuthority('job_post:" + action + "') or hasAuthority('job_post:*'))");
    }
}
