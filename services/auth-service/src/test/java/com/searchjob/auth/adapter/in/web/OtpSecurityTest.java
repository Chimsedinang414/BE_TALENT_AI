package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.auth.adapter.in.web.mapper.AuthWebMapper;
import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.ChangePasswordCommand;
import com.searchjob.auth.application.port.in.LoginCommand;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.RbacUseCases;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.ResetPasswordCommand;
import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.application.port.in.SocialLoginCommand;
import com.searchjob.auth.application.port.in.UpdateMeCommand;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.security.SecurityConfig;
import com.searchjob.auth.security.jwt.JwtAuthenticationEntryPoint;
import com.searchjob.auth.security.jwt.JwtAuthenticationFilter;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import com.searchjob.auth.security.userdetails.UserDetailsServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithSecurityContextTestExecutionListener;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        AuthWebMapper.class,
        GlobalExceptionHandler.class,
        OtpSecurityTest.StubBeansConfig.class
})
@TestExecutionListeners({
        DependencyInjectionTestExecutionListener.class,
        ServletTestExecutionListener.class,
        WithSecurityContextTestExecutionListener.class
})
class OtpSecurityTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StubPasswordUseCases passwordUseCases;

    @BeforeEach
    void resetStub() {
        passwordUseCases.lastVerifiedToken = null;
        passwordUseCases.failWithInvalidOtp = false;
    }

    @Test
    void anonymousUserCanVerifyOtp() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(passwordUseCases.lastVerifiedToken).isEqualTo("123456");
    }

    @Test
    void invalidOtpStillFailsValidation() throws Exception {
        passwordUseCases.failWithInvalidOtp = true;

        mvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"654321\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_TOKEN_INVALID"));
    }

    @Test
    void blankOtpIsRejectedBeforeCallingService() throws Exception {
        mvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors").isArray());

        assertThat(passwordUseCases.lastVerifiedToken).isNull();
    }

    @Test
    void profileStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    static class StubPasswordUseCases implements PasswordUseCases {
        String lastVerifiedToken;
        boolean failWithInvalidOtp;

        @Override public void changePassword(UUID userId, ChangePasswordCommand command) {}
        @Override public void requestPasswordReset(String email) {}
        @Override public void resetPassword(ResetPasswordCommand command) {}

        @Override
        public void verifyOtp(String token) {
            lastVerifiedToken = token;
            if (failWithInvalidOtp) {
                throw new PasswordResetTokenInvalidException("Invalid OTP");
            }
        }
    }

    @TestConfiguration
    static class StubBeansConfig {

        @Bean
        StubPasswordUseCases stubPasswordUseCases() {
            return new StubPasswordUseCases();
        }

        @Bean
        AuthUseCases authUseCases() {
            return new AuthUseCases() {
                @Override public AuthResult register(RegisterCommand c) { return null; }
                @Override public AuthResult login(LoginCommand c) { return null; }
                @Override public TokenPair refreshToken(String r) { return null; }
                @Override public void logout(String r, String a) {}
                @Override public User getProfile(UUID id) { return null; }
                @Override public User updateProfile(UUID id, UpdateMeCommand c) { return null; }
            };
        }

        @Bean
        RbacUseCases rbacUseCases() {
            return (userId, resource, action) -> false;
        }

        @Bean
        SocialAuthUseCase socialAuthUseCase() {
            return command -> null;
        }

        @Bean
        JwtTokenProvider jwtTokenProvider() {
            return new JwtTokenProvider("dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==", 900000, 604800000);
        }

        @Bean
        UserPersistencePort userPersistencePort() {
            return new UserPersistencePort() {
                @Override public Optional<User> findByEmail(String email) { return Optional.empty(); }
                @Override public boolean existsByEmail(String email) { return false; }
                @Override public Optional<User> findById(UUID id) { return Optional.empty(); }
                @Override public User save(User user) { return user; }
            };
        }

        @Bean
        UserDetailsServiceImpl userDetailsService(UserPersistencePort userPersistencePort) {
            return new UserDetailsServiceImpl(userPersistencePort);
        }
    }
}
