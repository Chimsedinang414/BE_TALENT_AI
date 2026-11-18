package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.ChangePasswordRequest;
import com.searchjob.auth.dto.request.ForgotPasswordRequest;
import com.searchjob.auth.dto.request.ResetPasswordRequest;
import com.searchjob.auth.dto.request.VerifyOtpRequest;
import com.searchjob.auth.entity.PasswordResetToken;
import com.searchjob.auth.entity.User;
import com.searchjob.auth.entity.UserStatus;
import com.searchjob.auth.exception.AccountDisabledException;
import com.searchjob.auth.exception.InvalidPasswordException;
import com.searchjob.auth.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.repository.PasswordResetTokenRepository;
import com.searchjob.auth.repository.RefreshTokenRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import com.searchjob.auth.service.mail.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordServiceTest {

    private UserRepository userRepository;
    private PasswordResetTokenRepository passwordResetTokenRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private PasswordEncoder passwordEncoder;
    private EmailService emailService;

    private PasswordService passwordService;

    // Test states
    private final Map<UUID, User> userDb = new HashMap<>();
    private final Map<String, User> userByEmailDb = new HashMap<>();
    private final Map<String, PasswordResetToken> tokenHashDb = new HashMap<>();
    private final List<PasswordResetToken> savedTokens = new ArrayList<>();
    private final List<UUID> revokedRefreshUserIds = new ArrayList<>();
    private final List<UUID> deletedTokenUserIds = new ArrayList<>();

    private AtomicBoolean emailSent;
    private AtomicReference<String> sentToEmail;
    private AtomicReference<String> sentToName;
    private AtomicReference<String> sentRawToken;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        userDb.clear();
        userByEmailDb.clear();
        tokenHashDb.clear();
        savedTokens.clear();
        revokedRefreshUserIds.clear();
        deletedTokenUserIds.clear();

        emailSent = new AtomicBoolean(false);
        sentToEmail = new AtomicReference<>();
        sentToName = new AtomicReference<>();
        sentRawToken = new AtomicReference<>();

        sampleUser = User.builder()
                .id(UUID.randomUUID())
                .email("user@example.com")
                .displayName("Sample User")
                .passwordHash("old_hashed_password")
                .status(UserStatus.ACTIVE)
                .build();

        userDb.put(sampleUser.getId(), sampleUser);
        userByEmailDb.put(sampleUser.getEmail(), sampleUser);

        userRepository = (UserRepository) Proxy.newProxyInstance(
                UserRepository.class.getClassLoader(),
                new Class<?>[]{UserRepository.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("findById".equals(name) && args != null && args.length == 1) {
                        return Optional.ofNullable(userDb.get(args[0]));
                    }
                    if ("findByEmail".equals(name) && args != null && args.length == 1) {
                        return Optional.ofNullable(userByEmailDb.get(args[0]));
                    }
                    if ("save".equals(name) && args != null && args.length == 1) {
                        User u = (User) args[0];
                        userDb.put(u.getId(), u);
                        userByEmailDb.put(u.getEmail(), u);
                        return u;
                    }
                    return null;
                }
        );

        passwordResetTokenRepository = (PasswordResetTokenRepository) Proxy.newProxyInstance(
                PasswordResetTokenRepository.class.getClassLoader(),
                new Class<?>[]{PasswordResetTokenRepository.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("deleteAllByUserId".equals(name) && args != null && args.length == 1) {
                        deletedTokenUserIds.add((UUID) args[0]);
                        return null;
                    }
                    if ("findByTokenHash".equals(name) && args != null && args.length == 1) {
                        return Optional.ofNullable(tokenHashDb.get(args[0]));
                    }
                    if ("save".equals(name) && args != null && args.length == 1) {
                        PasswordResetToken token = (PasswordResetToken) args[0];
                        savedTokens.add(token);
                        if (token.getTokenHash() != null) {
                            tokenHashDb.put(token.getTokenHash(), token);
                        }
                        return token;
                    }
                    return null;
                }
        );

        refreshTokenRepository = (RefreshTokenRepository) Proxy.newProxyInstance(
                RefreshTokenRepository.class.getClassLoader(),
                new Class<?>[]{RefreshTokenRepository.class},
                (proxy, method, args) -> {
                    if ("revokeAllByUserId".equals(method.getName()) && args != null && args.length == 1) {
                        revokedRefreshUserIds.add((UUID) args[0]);
                        return 1;
                    }
                    return null;
                }
        );

        passwordEncoder = (PasswordEncoder) Proxy.newProxyInstance(
                PasswordEncoder.class.getClassLoader(),
                new Class<?>[]{PasswordEncoder.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("matches".equals(name) && args != null && args.length == 2) {
                        CharSequence raw = (CharSequence) args[0];
                        String encoded = (String) args[1];
                        if ("old_hashed_password".equals(encoded)) {
                            return "OldPass123".equals(raw.toString());
                        }
                        return false;
                    }
                    if ("encode".equals(name) && args != null && args.length == 1) {
                        return "encoded_" + args[0];
                    }
                    return null;
                }
        );

        emailService = (recipientEmail, recipientName, resetToken) -> {
            emailSent.set(true);
            sentToEmail.set(recipientEmail);
            sentToName.set(recipientName);
            sentRawToken.set(resetToken);
        };

        passwordService = new PasswordService(
                userRepository,
                passwordResetTokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService
        );
    }

    @Test
    @DisplayName("should change password successfully when current password matches")
    void should_change_password_successfully_when_valid() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("OldPass123", "NewPass456", "NewPass456");

        passwordService.changePassword(userId, request);

        assertThat(sampleUser.getPasswordHash()).isEqualTo("encoded_NewPass456");
        assertThat(revokedRefreshUserIds).contains(userId);
    }

    @Test
    @DisplayName("should throw InvalidPasswordException when new password and confirm password do not match")
    void should_throw_when_new_passwords_do_not_match() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("OldPass123", "NewPass456", "DifferentPass");

        assertThatThrownBy(() -> passwordService.changePassword(userId, request))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("do not match");
    }

    @Test
    @DisplayName("should throw InvalidPasswordException when current password does not match")
    void should_throw_when_current_password_is_incorrect() {
        UUID userId = sampleUser.getId();
        ChangePasswordRequest request = new ChangePasswordRequest("WrongPass", "NewPass456", "NewPass456");

        assertThatThrownBy(() -> passwordService.changePassword(userId, request))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("Current password is incorrect");
    }

    @Test
    @DisplayName("should request password reset, save token and dispatch reset email with rawToken")
    void should_request_password_reset_and_dispatch_email_when_user_exists() {
        ForgotPasswordRequest request = new ForgotPasswordRequest("user@example.com");

        passwordService.requestPasswordReset(request);

        String rawToken = sentRawToken.get();
        assertThat(rawToken).matches("^\\d{6}$"); // 6-digit numeric OTP

        assertThat(deletedTokenUserIds).contains(sampleUser.getId());
        assertThat(savedTokens).hasSize(1);
        PasswordResetToken savedToken = savedTokens.get(0);
        assertThat(savedToken.getUser()).isEqualTo(sampleUser);
        assertThat(savedToken.getTokenHash()).isEqualTo(JwtTokenProvider.hashToken(rawToken));
        assertThat(savedToken.getExpiresAt()).isBeforeOrEqualTo(Instant.now().plus(5, ChronoUnit.MINUTES));

        // Verify email was dispatched
        assertThat(emailSent.get()).isTrue();
        assertThat(sentToEmail.get()).isEqualTo("user@example.com");
        assertThat(sentToName.get()).isEqualTo("Sample User");
        assertThat(sentRawToken.get()).isEqualTo(rawToken);
    }

    @Test
    @DisplayName("should not create a token or send email when user not found")
    void should_return_empty_when_email_not_found() {
        ForgotPasswordRequest request = new ForgotPasswordRequest("unknown@example.com");

        passwordService.requestPasswordReset(request);

        assertThat(savedTokens).isEmpty();
        assertThat(emailSent.get()).isFalse();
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
        tokenHashDb.put(tokenHash, resetToken);

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewSecret99", "NewSecret99");

        passwordService.resetPassword(request);

        assertThat(resetToken.isUsed()).isTrue();
        assertThat(sampleUser.getPasswordHash()).isEqualTo("encoded_NewSecret99");
        assertThat(revokedRefreshUserIds).contains(sampleUser.getId());
    }

    @Test
    @DisplayName("should verify a valid OTP without changing the password")
    void should_verify_valid_otp_without_resetting_password() {
        String rawToken = "123456";
        PasswordResetToken resetToken = PasswordResetToken.builder()
                .id(UUID.randomUUID())
                .user(sampleUser)
                .tokenHash(JwtTokenProvider.hashToken(rawToken))
                .expiresAt(Instant.now().plus(5, ChronoUnit.MINUTES))
                .usedAt(null)
                .build();
        tokenHashDb.put(resetToken.getTokenHash(), resetToken);

        passwordService.verifyOtp(new VerifyOtpRequest(rawToken));

        assertThat(resetToken.isUsed()).isFalse();
        assertThat(sampleUser.getPasswordHash()).isEqualTo("old_hashed_password");
        assertThat(revokedRefreshUserIds).isEmpty();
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
        tokenHashDb.put(tokenHash, resetToken);

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewSecret99", "NewSecret99");

        assertThatThrownBy(() -> passwordService.resetPassword(request))
                .isInstanceOf(PasswordResetTokenInvalidException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("should not fail requestPasswordReset even if emailService throws an exception")
    void should_not_fail_reset_request_when_email_fails() {
        EmailService failingEmailService = (recipientEmail, recipientName, resetToken) -> {
            throw new RuntimeException("SMTP Server Down");
        };

        PasswordService serviceWithFailingEmail = new PasswordService(
                userRepository,
                passwordResetTokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                failingEmailService
        );

        ForgotPasswordRequest request = new ForgotPasswordRequest("user@example.com");
        serviceWithFailingEmail.requestPasswordReset(request);

        assertThat(savedTokens).hasSize(1);
    }
}
