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
import com.searchjob.auth.exception.ResourceNotFoundException;
import com.searchjob.auth.repository.PasswordResetTokenRepository;
import com.searchjob.auth.repository.RefreshTokenRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import com.searchjob.auth.service.mail.EmailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class PasswordService {

    private static final Logger log = LoggerFactory.getLogger(PasswordService.class);
    private static final Duration RESET_TOKEN_VALIDITY = Duration.ofMinutes(5);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    @Autowired
    public PasswordService(
        UserRepository userRepository,
        PasswordResetTokenRepository passwordResetTokenRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        EmailService emailService
    ) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    public PasswordService(
        UserRepository userRepository,
        PasswordResetTokenRepository passwordResetTokenRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder
    ) {
        this(userRepository, passwordResetTokenRepository, refreshTokenRepository, passwordEncoder, null);
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new InvalidPasswordException("New password and confirm password do not match");
        }

        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (user.getStatus() == UserStatus.DISABLED) {
            throw new AccountDisabledException("Your account has been disabled");
        }

        if (user.getPasswordHash() != null) {
            if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
                throw new InvalidPasswordException("Current password is incorrect");
            }
            if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
                throw new InvalidPasswordException("New password cannot be the same as current password");
            }
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Revoke all existing refresh tokens for security
        refreshTokenRepository.revokeAllByUserId(userId);
        log.info("[PasswordService] Password successfully changed and active sessions revoked for user: {}", userId);
    }

    @Transactional
    public void requestPasswordReset(ForgotPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        Optional<User> userOptional = userRepository.findByEmail(email);

        if (userOptional.isEmpty()) {
            log.info("[PasswordService] Password reset requested for an unknown email");
            return;
        }

        User user = userOptional.get();
        if (user.getStatus() == UserStatus.DISABLED) {
            log.info("[PasswordService] Password reset requested for a disabled account");
            return;
        }

        // Delete any prior active tokens for this user
        passwordResetTokenRepository.deleteAllByUserId(user.getId());

        // Generate cryptographically secure 6-digit OTP code (100000 - 999999)
        int otpNumber = 100000 + SECURE_RANDOM.nextInt(900000);
        String rawToken = String.valueOf(otpNumber);
        String tokenHash = JwtTokenProvider.hashToken(rawToken);

        PasswordResetToken resetToken = PasswordResetToken.builder()
            .user(user)
            .tokenHash(tokenHash)
            .expiresAt(Instant.now().plus(RESET_TOKEN_VALIDITY))
            .build();

        passwordResetTokenRepository.save(resetToken);
        log.info("[PasswordService] Password reset token generated for user id={}", user.getId());

        if (emailService != null) {
            String recipientName = (user.getDisplayName() != null && !user.getDisplayName().isBlank())
                ? user.getDisplayName()
                : user.getEmail();
            try {
                emailService.sendPasswordResetEmail(user.getEmail(), recipientName, rawToken);
            } catch (Exception ex) {
                log.error("[PasswordService] Error requesting email dispatch for {}: {}", user.getEmail(), ex.getMessage());
            }
        }

    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new InvalidPasswordException("New password and confirm password do not match");
        }

        PasswordResetToken resetToken = findValidResetToken(request.getToken());

        resetToken.setUsedAt(Instant.now());
        passwordResetTokenRepository.save(resetToken);

        User user = resetToken.getUser();
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new AccountDisabledException("Your account has been disabled");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Invalidate all active sessions for this user
        refreshTokenRepository.revokeAllByUserId(user.getId());
        log.info("[PasswordService] Password successfully reset for user id={}, all active sessions revoked", user.getId());
    }

    @Transactional(readOnly = true)
    public void verifyOtp(VerifyOtpRequest request) {
        findValidResetToken(request.getToken());
    }

    private PasswordResetToken findValidResetToken(String rawToken) {
        String tokenHash = JwtTokenProvider.hashToken(rawToken.trim());
        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
            .orElseThrow(() -> new PasswordResetTokenInvalidException("Password reset token is invalid or does not exist"));

        if (resetToken.isUsed()) {
            throw new PasswordResetTokenInvalidException("Password reset token has already been used");
        }

        if (resetToken.isExpired()) {
            throw new PasswordResetTokenInvalidException("Password reset token has expired");
        }

        if (resetToken.getUser().getStatus() == UserStatus.DISABLED) {
            throw new AccountDisabledException("Your account has been disabled");
        }

        return resetToken;
    }
}
