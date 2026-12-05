package com.searchjob.auth.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.auth.adapter.in.web.dto.request.CheckPermissionRequest;
import com.searchjob.auth.adapter.in.web.dto.request.LoginRequest;
import com.searchjob.auth.adapter.in.web.dto.request.RefreshTokenRequest;
import com.searchjob.auth.adapter.in.web.dto.request.RegisterRequest;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.searchjob.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.ChangePasswordCommand;
import com.searchjob.auth.application.port.in.LoginCommand;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.ResetPasswordCommand;
import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.application.port.in.UpdateMeCommand;
import com.searchjob.auth.domain.exception.EmailAlreadyExistsException;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;
    private StubAuthUseCases authUseCases;
    private AuthController controller;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        authUseCases = new StubAuthUseCases();

        controller = new AuthController(
                authUseCases,
                (userId, resource, action) -> true,
                new NoOpPasswordUseCases(),
                command -> authUseCases.sampleResult()
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/auth/register returns 201 Created with envelope user and tokens")
    void registerReturns201Created() throws Exception {
        RegisterRequest req = new RegisterRequest("cand@example.com", "Password@123", "Nguyen Van A", RoleName.CANDIDATE);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.user.email").value("cand@example.com"))
                .andExpect(jsonPath("$.data.user.roles[0]").value("CANDIDATE"))
                .andExpect(jsonPath("$.data.tokens.accessToken").value("acc-123"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/register maps duplicate email to 409 EMAIL_ALREADY_EXISTS")
    void registerDuplicateEmailReturns409() throws Exception {
        authUseCases.failDuplicateEmail = true;
        RegisterRequest req = new RegisterRequest("cand@example.com", "Password@123", "Nguyen Van A", RoleName.CANDIDATE);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login returns 200 OK with camelCase AuthResponse and forwards client IP")
    void loginReturns200() throws Exception {
        LoginRequest req = new LoginRequest("cand@example.com", "Password@123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "198.51.100.42, 10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tokens.tokenType").value("Bearer"));

        assertEquals("198.51.100.42", authUseCases.lastLoginCommand.clientIp());
    }

    @Test
    @DisplayName("POST /api/v1/auth/refresh wraps tokens under data.tokens")
    void refreshReturnsTokensEnvelope() throws Exception {
        RefreshTokenRequest req = new RefreshTokenRequest("raw-refresh-token");

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tokens.refreshToken").value("ref-123"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/check-permission allows self and ADMIN, rejects non-admin checking another user")
    void checkPermissionEnforcesOwnershipOrAdmin() {
        UUID selfId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();

        CustomUserDetails candidate = new CustomUserDetails(
                selfId, "cand@example.com", "hash", "Candidate", true,
                Set.of(new SimpleGrantedAuthority("ROLE_CANDIDATE")));
        CustomUserDetails admin = new CustomUserDetails(
                UUID.randomUUID(), "admin@example.com", "hash", "Admin", true,
                Set.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        var selfRes = controller.checkPermission(candidate, new CheckPermissionRequest(selfId, "job", "read"));
        assertEquals(200, selfRes.getStatusCode().value());

        var adminRes = controller.checkPermission(admin, new CheckPermissionRequest(otherId, "job", "read"));
        assertEquals(200, adminRes.getStatusCode().value());

        assertThrows(AccessDeniedException.class, () ->
                controller.checkPermission(candidate, new CheckPermissionRequest(otherId, "job", "read")));
    }

    private static class StubAuthUseCases implements AuthUseCases {
        boolean failDuplicateEmail;
        LoginCommand lastLoginCommand;

        AuthResult sampleResult() {
            Role role = new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of());
            User user = new User(
                    UUID.randomUUID(), "cand@example.com", "hash", "Nguyen Van A",
                    null, null, null, UserStatus.ACTIVE, false, Set.of(role),
                    Instant.now(), Instant.now());
            return new AuthResult(user, new TokenPair("acc-123", "ref-123", "Bearer", 900L));
        }

        @Override
        public AuthResult register(RegisterCommand command) {
            if (failDuplicateEmail) {
                throw new EmailAlreadyExistsException("An account with email " + command.email() + " already exists");
            }
            return sampleResult();
        }

        @Override
        public AuthResult login(LoginCommand command) {
            this.lastLoginCommand = command;
            return sampleResult();
        }

        @Override
        public TokenPair refreshToken(String rawRefreshToken) {
            return new TokenPair("acc-new", "ref-123", "Bearer", 900L);
        }

        @Override public void logout(String rawRefreshToken, String rawAccessToken) {}
        @Override public User getProfile(UUID userId) { return sampleResult().user(); }
        @Override public User updateProfile(UUID userId, UpdateMeCommand command) { return sampleResult().user(); }
    }

    private static class NoOpPasswordUseCases implements PasswordUseCases {
        @Override public void changePassword(UUID userId, ChangePasswordCommand command) {}
        @Override public void requestPasswordReset(String email) {}
        @Override public void verifyOtp(String token) {}
        @Override public void resetPassword(ResetPasswordCommand command) {}
    }
}
