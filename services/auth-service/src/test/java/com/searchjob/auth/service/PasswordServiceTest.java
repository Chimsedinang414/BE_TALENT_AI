package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.ChangePasswordRequest;
import com.searchjob.auth.dto.request.ForgotPasswordRequest;
import com.searchjob.auth.dto.request.ResetPasswordRequest;
import com.searchjob.auth.entity.PasswordResetToken;
import com.searchjob.auth.entity.User;
import com.searchjob.auth.entity.UserStatus;
import com.searchjob.auth.exception.AccountDisabledException;
import com.searchjob.auth.exception.InvalidPasswordException;
import com.searchjob.auth.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.exception.ResourceNotFoundException;
import com.searchjob.auth.repository.PasswordResetTokenRepository;
import com.searchjob.auth.repository.RefreshTokenRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private PasswordService passwordService;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        passwordService = new PasswordService(
            userRepository,
            passwordResetTokenRepository,
            refreshTokenRepository,
            passwordEncoder
        );

        sampleUser = User.builder()
            .id(UUID.randomUUID())
            .email("user@example.com")
            .displayName("Sample User")
            .passwordHash("old_hashed_password")
            .status(UserStatus.ACTIVE)
            .build();
    }

    @Test
    @DisplayName("should change password successfully when current password matches")
    void should_change_password_successfully_when_valid() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("OldPass123", "NewPass456", "NewPass456");

        when(userRepository.findById(userId)).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("OldPass123", "old_hashed_password")).thenReturn(true);
        when(passwordEncoder.matches("NewPass456", "old_hashed_password")).thenReturn(false);
        when(passwordEncoder.encode("NewPass456")).thenReturn("new_hashed_password");

        passwordService.changePassword(userId, request);

        assertThat(sampleUser.getPasswordHash()).isEqualTo("new_hashed_password");
        verify(userRepository).save(sampleUser);
        verify(refreshTokenRepository).revokeAllByUserId(userId);
    }

    @Test
    @DisplayName("should throw InvalidPasswordException when new password and confirm password do not match")
    void should_throw_when_new_passwords_do_not_match() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("OldPass123", "NewPass456", "DifferentPass");

        assertThatThrownBy(() -> passwordService.changePassword(userId, request))
            .isInstanceOf(InvalidPasswordException.class)
            .hasMessageContaining("do not match");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("should throw InvalidPasswordException when current password does not match")
    void should_throw_when_current_password_is_incorrect() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("WrongPass", "NewPass456", "NewPass456");

        when(userRepository.findById(userId)).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("WrongPass", "old_hashed_password")).thenReturn(false);

        assertThatThrownBy(() -> passwordService.changePassword(userId, request))
            .isInstanceOf(InvalidPasswordException.class)
            .hasMessageContaining("Current password is incorrect");
    }

    @Test
    @DisplayName("should request password reset and return token when user exists")
    void should_request_password_reset_when_user_exists() {
        ForgotPasswordRequest request = new ForgotPasswordRequest("user@example.com");
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(sampleUser));

        Optional<String> tokenOpt = passwordService.requestPasswordReset(request);

        assertThat(tokenOpt).isPresent();
        assertThat(tokenOpt.get()).hasSize(64); // 32 bytes hex = 64 characters
        verify(passwordResetTokenRepository).deleteAllByUserId(sampleUser.getId());
        verify(passwordResetTokenRepository).save(any(PasswordResetToken.class));
    }

    @Test
    @DisplayName("should return empty optional when requesting password reset for unknown email")
    void should_return_empty_when_email_not_found() {
        ForgotPasswordRequest request = new ForgotPasswordRequest("unknown@example.com");
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        Optional<String> tokenOpt = passwordService.requestPasswordReset(request);

        assertThat(tokenOpt).isEmpty();
        verify(passwordResetTokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("should reset password successfully when token is valid")
    void should_reset_password_when_token_is_valid() {
        String rawToken = "my_reset_token_123";
        String tokenHash = JwtTokenProvider.hashToken(rawToken);

        PasswordResetToken resetToken = PasswordResetToken.builder()
            .id(UUID.randomUUID())
            .user(sampleUser)
            .tokenHash(tokenHash)
            .expiresAt(Instant.now().plus(15, ChronoUnit.MINUTES))
            .usedAt(null)
            .build();

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewSecret99", "NewSecret99");

        when(passwordResetTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(resetToken));
        when(passwordEncoder.encode("NewSecret99")).thenReturn("new_encoded_secret");

        passwordService.resetPassword(request);

        assertThat(resetToken.isUsed()).isTrue();
        assertThat(sampleUser.getPasswordHash()).isEqualTo("new_encoded_secret");
        verify(passwordResetTokenRepository).save(resetToken);
        verify(userRepository).save(sampleUser);
        verify(refreshTokenRepository).revokeAllByUserId(sampleUser.getId());
    }

    @Test
    @DisplayName("should throw PasswordResetTokenInvalidException when token is expired")
    void should_throw_when_token_is_expired() {
        String rawToken = "expired_token";
        String tokenHash = JwtTokenProvider.hashToken(rawToken);

        PasswordResetToken resetToken = PasswordResetToken.builder()
            .id(UUID.randomUUID())
            .user(sampleUser)
            .tokenHash(tokenHash)
            .expiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))
            .usedAt(null)
            .build();

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewSecret99", "NewSecret99");

        when(passwordResetTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(resetToken));

        assertThatThrownBy(() -> passwordService.resetPassword(request))
            .isInstanceOf(PasswordResetTokenInvalidException.class)
            .hasMessageContaining("expired");
    }
}
