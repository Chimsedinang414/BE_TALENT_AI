package com.searchjob.auth.security;

import com.searchjob.auth.security.jwt.JwtAuthenticationEntryPoint;
import com.searchjob.auth.security.jwt.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationEntryPoint unauthorizedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final AuthorizationAuditFilter authorizationAuditFilter;
    private final String corsOrigins;

    public SecurityConfig(
        JwtAuthenticationEntryPoint unauthorizedHandler,
        JwtAuthenticationFilter jwtAuthenticationFilter,
        AuthorizationAuditFilter authorizationAuditFilter,
        @Value("${app.cors.allowed-origins:http://localhost:3000,https://talentai.me,https://www.talentai.me}") String corsOrigins
    ) {
        this.unauthorizedHandler = unauthorizedHandler;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authorizationAuditFilter = authorizationAuditFilter;
        this.corsOrigins = corsOrigins;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${app.expose-api-docs:true}") boolean exposeApiDocs,
            @Value("${NOTIFICATION_LOOKUP_TOKEN:}") String notificationToken,
            @Value("${app.expose-actuator:false}") boolean exposeActuator) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .exceptionHandling(exception -> exception.authenticationEntryPoint(unauthorizedHandler))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/auth/register",
                    "/api/v1/auth/login",
                    "/api/v1/auth/social-login",
                    "/api/v1/auth/refresh",
                    "/api/v1/auth/logout",
                    "/api/v1/auth/forgot-password",
                    "/api/v1/auth/verify-otp",
                    "/api/v1/auth/reset-password"
                ).permitAll()
                .requestMatchers("/health", "/ready", "/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers("/actuator/**").access((authentication, context) ->
                        new org.springframework.security.authorization.AuthorizationDecision(exposeActuator))
                .requestMatchers(
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**"
                ).access((authentication, context) ->
                        new org.springframework.security.authorization.AuthorizationDecision(exposeApiDocs))
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST,
                        "/api/v1/auth/change-password",
                        "/api/v1/auth/check-permission",
                        "/api/v1/auth/create-job-test").authenticated()
                .requestMatchers(HttpMethod.GET,
                        "/api/v1/auth/me",
                        "/api/v1/auth/candidate-dashboard",
                        "/api/v1/auth/recruiter-dashboard",
                        "/api/v1/auth/admin-dashboard",
                        "/api/v1/me").authenticated()
                .requestMatchers(HttpMethod.PATCH, "/api/v1/auth/me", "/api/v1/me").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/v1/me/avatar").authenticated()
                .requestMatchers(HttpMethod.DELETE, "/api/v1/me/avatar").authenticated()
                .requestMatchers(HttpMethod.GET, "/internal/notifications/recruiters/*/email")
                    .access((authentication, context) -> new org.springframework.security.authorization.AuthorizationDecision(
                            validNotificationToken(notificationToken, context.getRequest().getHeader("X-Service-Token"))))
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .anyRequest().denyAll()
            );

        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        http.addFilterAfter(authorizationAuditFilter, JwtAuthenticationFilter.class);

        return http.build();
    }

    static boolean validNotificationToken(String expected, String supplied) {
        return expected != null && !expected.isBlank() && expected.length() >= 32 && supplied != null
                && java.security.MessageDigest.isEqual(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        List<String> origins = Arrays.stream(corsOrigins.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins.isEmpty() ? List.of("http://localhost:3000") : origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-ID"));
        configuration.setExposedHeaders(List.of("Authorization"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
