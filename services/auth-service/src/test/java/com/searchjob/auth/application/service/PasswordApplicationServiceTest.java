package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.ChangePasswordCommand;
import com.searchjob.auth.application.port.in.ResetPasswordCommand;
import com.searchjob.auth.application.port.out.EmailNotificationPort;
import com.searchjob.auth.application.port.out.PasswordHasherPort;
import com.searchjob.auth.application.port.out.PasswordResetTokenPersistencePort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.InvalidPasswordException;
import com.searchjob.auth.domain.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.domain.model.PasswordResetToken;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordApplicationServiceTest {

    private InMemoryUserPort userPort;
    private InMemoryResetTokenPort resetTokenPort;
    private InMemoryRefreshTokenPort refreshTokenPort;
    private RecordingEmailPort emailPort;
    private PasswordApplicationService passwordService;
    private User activeUser;

    @BeforeEach
    void setUp() {
        userPort = new InMemoryUserPort();
        resetTokenPort = new InMemoryResetTokenPort();
        refreshTokenPort = new InMemoryRefreshTokenPort();
        emailPort = new RecordingEmailPort();

        passwordService = new PasswordApplicationService(
                userPort,
                resetTokenPort,
                refreshTokenPort,
                new StubPasswordHasher(),
                emailPort,
                new DirectTransactionPort()
        );

        Role role = new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of());
        activeUser = userPort.save(User.registerLocal("alice@example.com", "hashed:Old@1234", "Alice", role));
        refreshTokenPort.save(RefreshToken.issueForUser(
                activeUser.getId(), "active-refresh-hash", Instant.now().plusSeconds(3600)));
    }

    @Test
    @DisplayName("Should update password and revoke all active refresh sessions")
    void should_changePasswordAndRevokeSessions_when_validCommand() {
        passwordService.changePassword(activeUser.getId(),
                new ChangePasswordCommand("Old@1234", "New@12345", "New@12345"));

        User updated = userPort.findById(activeUser.getId()).orElseThrow();
        assertThat(updated.getPasswordHash()).isEqualTo("hashed:New@12345");
        assertThat(refreshTokenPort.allForUser(activeUser.getId())).allMatch(RefreshToken::isRevoked);
    }

    @Test
    @DisplayName("Should reject password change when confirm password mismatches or current password invalid")
    void should_throwInvalidPassword_when_validationFails() {
        assertThatThrownBy(() -> passwordService.changePassword(activeUser.getId(),
                new ChangePasswordCommand("Old@1234", "New@12345", "Mismatch@1")))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("do not match");

        assertThatThrownBy(() -> passwordService.changePassword(activeUser.getId(),
                new ChangePasswordCommand("Wrong@123", "New@12345", "New@12345")))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("incorrect");

        assertThatThrownBy(() -> passwordService.changePassword(activeUser.getId(),
                new ChangePasswordCommand("Old@1234", "Old@1234", "Old@1234")))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("cannot be the same");
    }

    @Test
    @DisplayName("Should allow setting an initial password for a social-only user")
    void should_setInitialPassword_when_socialUserHasNoPassword() {
        Role role = new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of());
        User socialUser = userPort.save(User.registerSocial("soc@example.com", "Social", null, role));

        passwordService.changePassword(socialUser.getId(),
                new ChangePasswordCommand("ignored", "Fresh@123", "Fresh@123"));

        assertThat(userPort.findById(socialUser.getId()).orElseThrow().getPasswordHash())
                .isEqualTo("hashed:Fresh@123");
    }

    @Test
    @DisplayName("Should generate 6-digit OTP, store hash, and dispatch email notification")
    void should_generateOtpAndSendEmail_when_requestPasswordReset() {
        passwordService.requestPasswordReset("  ALICE@example.com ");

        assertThat(emailPort.sentEmails).hasSize(1);
        SentEmail sent = emailPort.sentEmails.get(0);
        assertThat(sent.recipientEmail()).isEqualTo("alice@example.com");
        assertThat(sent.otpCode()).matches("^\\d{6}$");
        assertThat(resetTokenPort.findByTokenHash(TokenHashUtils.sha256Hex(sent.otpCode()))).isPresent();
    }

    @Test
    @DisplayName("Should silently ignore forgot-password requests for unknown or disabled accounts")
    void should_ignoreSilently_when_emailUnknownOrDisabled() {
        passwordService.requestPasswordReset("missing@example.com");
        assertThat(emailPort.sentEmails).isEmpty();

        activeUser.setStatus(UserStatus.DISABLED);
        userPort.save(activeUser);
        passwordService.requestPasswordReset("alice@example.com");
        assertThat(emailPort.sentEmails).isEmpty();
    }

    @Test
    @DisplayName("Should swallow email dispatch failure after persisting OTP")
    void should_succeedSilently_when_emailSendingFails() {
        emailPort.throwOnSend = true;

        assertThatNoException().isThrownBy(() -> passwordService.requestPasswordReset("alice@example.com"));
        assertThat(resetTokenPort.tokens).hasSize(1);
    }

    @Test
    @DisplayName("Should verify valid OTP and reject missing, expired, or used OTPs")
    void should_verifyAndRejectInvalidOtps() {
        passwordService.requestPasswordReset("alice@example.com");
        String otp = emailPort.sentEmails.get(0).otpCode();

        assertThatNoException().isThrownBy(() -> passwordService.verifyOtp(otp));

        assertThatThrownBy(() -> passwordService.verifyOtp("000000"))
                .isInstanceOf(PasswordResetTokenInvalidException.class);

        PasswordResetToken expired = PasswordResetToken.createForUser(
                activeUser.getId(), TokenHashUtils.sha256Hex("111222"), Instant.now().minusSeconds(10));
        resetTokenPort.save(expired);

        assertThatThrownBy(() -> passwordService.verifyOtp("111222"))
                .isInstanceOf(PasswordResetTokenInvalidException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("Should reset password, mark OTP used, and revoke active sessions")
    void should_resetPasswordAndMarkOtpUsed_when_validResetCommand() {
        passwordService.requestPasswordReset("alice@example.com");
        String otp = emailPort.sentEmails.get(0).otpCode();

        passwordService.resetPassword(new ResetPasswordCommand(otp, "Reset@999", "Reset@999"));

        assertThat(userPort.findById(activeUser.getId()).orElseThrow().getPasswordHash())
                .isEqualTo("hashed:Reset@999");
        assertThat(refreshTokenPort.allForUser(activeUser.getId())).allMatch(RefreshToken::isRevoked);

        assertThatThrownBy(() -> passwordService.verifyOtp(otp))
                .isInstanceOf(PasswordResetTokenInvalidException.class)
                .hasMessageContaining("already been used");
    }

    @Test
    @DisplayName("Should reject password reset when new and confirm password mismatch")
    void should_throwInvalidPassword_when_resetPasswordsMismatch() {
        assertThatThrownBy(() -> passwordService.resetPassword(
                new ResetPasswordCommand("123456", "New@1234", "Other@1234")))
                .isInstanceOf(InvalidPasswordException.class);
    }

    private record SentEmail(String recipientEmail, String recipientName, String otpCode) {
    }

    private static final class RecordingEmailPort implements EmailNotificationPort {
        private final List<SentEmail> sentEmails = new ArrayList<>();
        private boolean throwOnSend = false;

        @Override
        public void sendPasswordResetEmail(String recipientEmail, String recipientName, String resetToken) {
            if (throwOnSend) {
                throw new RuntimeException("SMTP unavailable");
            }
            sentEmails.add(new SentEmail(recipientEmail, recipientName, resetToken));
        }
    }

    private static final class InMemoryUserPort implements UserPersistencePort {
        private final Map<UUID, User> users = new HashMap<>();

        @Override
        public Optional<User> findByEmail(String email) {
            return users.values().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst();
        }

        @Override
        public boolean existsByEmail(String email) {
            return findByEmail(email).isPresent();
        }

        @Override
        public Optional<User> findById(UUID id) {
            return Optional.ofNullable(users.get(id));
        }

        @Override
        public User save(User user) {
            if (user.getId() == null) {
                user.setId(UUID.randomUUID());
            }
            users.put(user.getId(), user);
            return user;
        }
    }

    private static final class InMemoryResetTokenPort implements PasswordResetTokenPersistencePort {
        private final Map<UUID, PasswordResetToken> tokens = new HashMap<>();

        @Override
        public Optional<PasswordResetToken> findByTokenHash(String tokenHash) {
            return tokens.values().stream().filter(t -> tokenHash.equals(t.getTokenHash())).findFirst();
        }

        @Override
        public PasswordResetToken save(PasswordResetToken token) {
            if (token.getId() == null) {
                token.setId(UUID.randomUUID());
            }
            tokens.put(token.getId(), token);
            return token;
        }

        @Override
        public void deleteAllByUserId(UUID userId) {
            tokens.values().removeIf(t -> userId.equals(t.getUserId()));
        }
    }

    private static final class InMemoryRefreshTokenPort implements RefreshTokenPersistencePort {
        private final Map<UUID, RefreshToken> tokens = new HashMap<>();

        @Override
        public Optional<RefreshToken> findByTokenHash(String tokenHash) {
            return tokens.values().stream().filter(t -> tokenHash.equals(t.getTokenHash())).findFirst();
        }

        @Override
        public RefreshToken save(RefreshToken refreshToken) {
            if (refreshToken.getId() == null) {
                refreshToken.setId(UUID.randomUUID());
            }
            tokens.put(refreshToken.getId(), refreshToken);
            return refreshToken;
        }

        @Override
        public void revokeAllByUserId(UUID userId) {
            Instant now = Instant.now();
            tokens.values().stream()
                    .filter(t -> userId.equals(t.getUserId()) && !t.isRevoked())
                    .forEach(t -> t.revoke(now));
        }

        private List<RefreshToken> allForUser(UUID userId) {
            return tokens.values().stream().filter(t -> userId.equals(t.getUserId())).toList();
        }
    }

    private static final class StubPasswordHasher implements PasswordHasherPort {
        @Override
        public String encode(String rawPassword) {
            return "hashed:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String encodedPassword) {
            return ("hashed:" + rawPassword).equals(encodedPassword);
        }
    }

    private static final class DirectTransactionPort implements TransactionPort {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }

        @Override
        public <T> T inReadOnlyTransaction(Supplier<T> action) {
            return action.get();
        }
    }
}
