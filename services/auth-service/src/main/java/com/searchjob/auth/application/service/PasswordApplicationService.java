package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.ChangePasswordCommand;
import com.searchjob.auth.application.port.in.PasswordUseCases;
import com.searchjob.auth.application.port.in.ResetPasswordCommand;
import com.searchjob.auth.application.port.out.EmailNotificationPort;
import com.searchjob.auth.application.port.out.PasswordHasherPort;
import com.searchjob.auth.application.port.out.PasswordResetTokenPersistencePort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.InvalidPasswordException;
import com.searchjob.auth.domain.exception.PasswordResetTokenInvalidException;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.PasswordResetToken;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.service.EmailNormalizer;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Pure Java application service implementing password change, OTP issuance, verification, and reset. */
public class PasswordApplicationService implements PasswordUseCases {

    private static final Logger log = LoggerFactory.getLogger(PasswordApplicationService.class);
    private static final Duration RESET_TOKEN_VALIDITY = Duration.ofMinutes(5);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserPersistencePort userPort;
    private final PasswordResetTokenPersistencePort passwordResetTokenPort;
    private final RefreshTokenPersistencePort refreshTokenPort;
    private final PasswordHasherPort passwordHasherPort;
    private final EmailNotificationPort emailNotificationPort;
    private final TransactionPort transactionPort;

    public PasswordApplicationService(
            UserPersistencePort userPort,
            PasswordResetTokenPersistencePort passwordResetTokenPort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort,
            EmailNotificationPort emailNotificationPort,
            TransactionPort transactionPort) {
        this.userPort = userPort;
        this.passwordResetTokenPort = passwordResetTokenPort;
        this.refreshTokenPort = refreshTokenPort;
        this.passwordHasherPort = passwordHasherPort;
        this.emailNotificationPort = emailNotificationPort;
        this.transactionPort = transactionPort;
    }

    public PasswordApplicationService(
            UserPersistencePort userPort,
            PasswordResetTokenPersistencePort passwordResetTokenPort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort) {
        this(userPort, passwordResetTokenPort, refreshTokenPort, passwordHasherPort, null, null);
    }

    @Override
    public void changePassword(UUID userId, ChangePasswordCommand command) {
        TransactionSupport.runInTransaction(transactionPort, () -> {
            if (!command.newPassword().equals(command.confirmPassword())) {
                throw new InvalidPasswordException("New password and confirm password do not match");
            }

            User user = userPort.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
            user.assertActive("Your account has been disabled");

            if (user.getPasswordHash() != null) {
                if (!passwordHasherPort.matches(command.currentPassword(), user.getPasswordHash())) {
                    throw new InvalidPasswordException("Current password is incorrect");
                }
                if (passwordHasherPort.matches(command.newPassword(), user.getPasswordHash())) {
                    throw new InvalidPasswordException("New password cannot be the same as current password");
                }
            }

            user.setPasswordHash(passwordHasherPort.encode(command.newPassword()));
            userPort.save(user);

            refreshTokenPort.revokeAllByUserId(userId);
            log.info("[PasswordService] Password successfully changed and active sessions revoked for user: {}", userId);
        });
    }

    @Override
    public void requestPasswordReset(String rawEmail) {
        TransactionSupport.runInTransaction(transactionPort, () -> {
            String email = EmailNormalizer.canonicalize(rawEmail);
            if (email == null) {
                log.info("[PasswordService] Password reset requested for a blank email");
                return;
            }
            Optional<User> userOptional = userPort.findByEmail(email);

            if (userOptional.isEmpty()) {
                log.info("[PasswordService] Password reset requested for an unknown email");
                return;
            }

            User user = userOptional.get();
            if (user.getStatus() == com.searchjob.auth.domain.model.UserStatus.DISABLED) {
                log.info("[PasswordService] Password reset requested for a disabled account");
                return;
            }

            passwordResetTokenPort.deleteAllByUserId(user.getId());

            int otpNumber = 100000 + SECURE_RANDOM.nextInt(900000);
            String rawToken = String.valueOf(otpNumber);
            String tokenHash = TokenHashUtils.sha256Hex(rawToken);

            passwordResetTokenPort.save(PasswordResetToken.createForUser(
                    user.getId(), tokenHash, Instant.now().plus(RESET_TOKEN_VALIDITY)));
            log.info("[PasswordService] Password reset token generated for user id={}", user.getId());

            dispatchResetEmailSafely(user, rawToken);
        });
    }

    @Override
    public void verifyOtp(String rawToken) {
        TransactionSupport.runInReadOnlyTransaction(transactionPort, () -> findValidResetToken(rawToken));
    }

    @Override
    public void resetPassword(ResetPasswordCommand command) {
        TransactionSupport.runInTransaction(transactionPort, () -> {
            if (!command.newPassword().equals(command.confirmPassword())) {
                throw new InvalidPasswordException("New password and confirm password do not match");
            }

            ValidTokenWithUser valid = findValidResetToken(command.token());
            PasswordResetToken resetToken = valid.token();
            User user = valid.user();

            resetToken.markUsed(Instant.now());
            passwordResetTokenPort.save(resetToken);

            user.setPasswordHash(passwordHasherPort.encode(command.newPassword()));
            userPort.save(user);

            refreshTokenPort.revokeAllByUserId(user.getId());
            log.info("[PasswordService] Password successfully reset for user id={}, all active sessions revoked",
                    user.getId());
        });
    }

    private ValidTokenWithUser findValidResetToken(String rawToken) {
        String tokenHash = TokenHashUtils.sha256Hex(rawToken.trim());
        PasswordResetToken resetToken = passwordResetTokenPort.findByTokenHash(tokenHash)
                .orElseThrow(() -> new PasswordResetTokenInvalidException(
                        "Password reset token is invalid or does not exist"));

        resetToken.assertUsable();

        User user = userPort.findById(resetToken.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + resetToken.getUserId()));
        user.assertActive("Your account has been disabled");

        return new ValidTokenWithUser(resetToken, user);
    }

    private void dispatchResetEmailSafely(User user, String rawToken) {
        if (emailNotificationPort == null) {
            return;
        }
        String recipientName = (user.getDisplayName() != null && !user.getDisplayName().isBlank())
                ? user.getDisplayName()
                : user.getEmail();
        try {
            emailNotificationPort.sendPasswordResetEmail(user.getEmail(), recipientName, rawToken);
        } catch (Exception ex) {
            log.error("[PasswordService] Error requesting email dispatch for {}: {}",
                    EmailNormalizer.mask(user.getEmail()), ex.getMessage());
        }
    }

    private record ValidTokenWithUser(PasswordResetToken token, User user) {
    }
}
