package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.AuthUseCases;
import com.searchjob.auth.application.port.in.LoginCommand;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.UpdateMeCommand;
import com.searchjob.auth.application.port.out.LoginAttemptPort;
import com.searchjob.auth.application.port.out.PasswordHasherPort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.AccountDisabledException;
import com.searchjob.auth.domain.exception.EmailAlreadyExistsException;
import com.searchjob.auth.domain.exception.InvalidCredentialsException;
import com.searchjob.auth.domain.exception.RefreshTokenInvalidException;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.UUID;

/** Pure Java application service implementing registration, login, token refresh, logout, and profile updates. */
public class AuthApplicationService implements AuthUseCases {

    private static final Logger log = LoggerFactory.getLogger(AuthApplicationService.class);

    private final UserPersistencePort userPort;
    private final RefreshTokenPersistencePort refreshTokenPort;
    private final PasswordHasherPort passwordHasherPort;
    private final TokenProviderPort tokenProviderPort;
    private final TokenRevocationPort tokenRevocationPort;
    private final TransactionPort transactionPort;
    private final LoginAttemptPort loginAttemptPort;
    private final TokenSessionIssuer sessionIssuer;

    public AuthApplicationService(
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort,
            TokenProviderPort tokenProviderPort,
            TokenRevocationPort tokenRevocationPort,
            TransactionPort transactionPort) {
        this(userPort, rolePort, refreshTokenPort, passwordHasherPort, tokenProviderPort,
                tokenRevocationPort, transactionPort, null);
    }

    public AuthApplicationService(
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            PasswordHasherPort passwordHasherPort,
            TokenProviderPort tokenProviderPort,
            TokenRevocationPort tokenRevocationPort,
            TransactionPort transactionPort,
            LoginAttemptPort loginAttemptPort) {
        this.userPort = userPort;
        this.refreshTokenPort = refreshTokenPort;
        this.passwordHasherPort = passwordHasherPort;
        this.tokenProviderPort = tokenProviderPort;
        this.tokenRevocationPort = tokenRevocationPort;
        this.transactionPort = transactionPort;
        this.loginAttemptPort = loginAttemptPort;
        this.sessionIssuer = new TokenSessionIssuer(tokenProviderPort, refreshTokenPort, rolePort);
    }

    @Override
    public AuthResult register(RegisterCommand command) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            String normalizedEmail = command.email().trim().toLowerCase();
            if (userPort.existsByEmail(normalizedEmail)) {
                throw new EmailAlreadyExistsException("An account with email " + command.email() + " already exists");
            }

            Role role = sessionIssuer.resolveOrCreateRegistrationRole(command.role());
            String passwordHash = passwordHasherPort.encode(command.password());
            User savedUser = userPort.save(User.registerLocal(normalizedEmail, passwordHash, command.displayName(), role));

            log.info("[Registration] New user registered successfully: id={}, email={}",
                    savedUser.getId(), savedUser.getEmail());

            return new AuthResult(savedUser, sessionIssuer.issueAndStoreTokens(savedUser));
        });
    }

    @Override
    public AuthResult login(LoginCommand command) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            String email = command.email().trim().toLowerCase();
            if (loginAttemptPort != null && loginAttemptPort.isLocked(email)) {
                throw new AccountDisabledException(
                        "Account temporarily locked due to too many failed login attempts. Please try again later.");
            }

            User user = userPort.findByEmail(email).orElse(null);
            if (user == null) {
                recordFailedAttemptAndThrowIfLocked(email);
                throw new InvalidCredentialsException("Invalid email or password");
            }

            if (user.getPasswordHash() == null) {
                throw new InvalidCredentialsException(
                        "Account was registered using a social provider. Please sign in with Google or Facebook, or reset your password.");
            }
            if (!passwordHasherPort.matches(command.password(), user.getPasswordHash())) {
                recordFailedAttemptAndThrowIfLocked(email);
                throw new InvalidCredentialsException("Invalid email or password");
            }

            // Check lock/disabled status only after password verification to avoid leaking account status.
            user.assertActive("Your account has been disabled");

            if (loginAttemptPort != null) {
                loginAttemptPort.clearFailedAttempts(email);
            }
            log.info("[Login] User authenticated successfully: id={}, email={}", user.getId(), user.getEmail());
            return new AuthResult(user, sessionIssuer.issueAndStoreTokens(user));
        });
    }

    private void recordFailedAttemptAndThrowIfLocked(String email) {
        if (loginAttemptPort == null) {
            return;
        }
        loginAttemptPort.recordFailedAttempt(email);
        if (loginAttemptPort.isLocked(email)) {
            throw new AccountDisabledException(
                    "Account temporarily locked due to too many failed login attempts. Please try again later.");
        }
    }

    @Override
    public TokenPair refreshToken(String rawRefreshToken) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            if (!tokenProviderPort.validateToken(rawRefreshToken)) {
                throw new RefreshTokenInvalidException("Refresh token is invalid or expired");
            }

            String tokenHash = TokenHashUtils.sha256Hex(rawRefreshToken);
            RefreshToken storedToken = refreshTokenPort.findByTokenHash(tokenHash)
                    .orElseThrow(() -> new RefreshTokenInvalidException("Refresh token not recognized"));

            if (storedToken.isRevoked()) {
                refreshTokenPort.revokeAllByUserId(storedToken.getUserId());
                throw new RefreshTokenInvalidException("Refresh token has already been revoked");
            }
            if (storedToken.isExpired()) {
                throw new RefreshTokenInvalidException("Refresh token has expired");
            }

            storedToken.revoke(Instant.now());
            refreshTokenPort.save(storedToken);

            User user = userPort.findById(storedToken.getUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + storedToken.getUserId()));
            user.assertActive("User account is disabled");

            return sessionIssuer.issueAndStoreTokens(user);
        });
    }

    @Override
    public void logout(String rawRefreshToken, String rawAccessToken) {
        TransactionSupport.runInTransaction(transactionPort, () -> {
            if (rawAccessToken != null && !rawAccessToken.isBlank()) {
                try {
                    String jti = tokenProviderPort.getJtiFromToken(rawAccessToken);
                    long ttlSeconds = tokenProviderPort.getAccessTokenExpirationSeconds();
                    tokenRevocationPort.blacklistToken(jti, ttlSeconds);
                } catch (Exception e) {
                    // Token may be invalid or expired; still revoke the refresh token below.
                    log.warn("[Logout] Could not blacklist access token: {}", e.getMessage());
                }
            }

            if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
                String tokenHash = TokenHashUtils.sha256Hex(rawRefreshToken);
                refreshTokenPort.findByTokenHash(tokenHash).ifPresent(token -> {
                    token.revoke(Instant.now());
                    refreshTokenPort.save(token);
                    log.info("[Logout] Refresh token revoked for user: {}", token.getUserId());
                });
            }
        });
    }

    @Override
    public User getProfile(UUID userId) {
        return TransactionSupport.inReadOnlyTransaction(transactionPort, () ->
                userPort.findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId)));
    }

    @Override
    public User updateProfile(UUID userId, UpdateMeCommand command) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            User user = userPort.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
            user.updateProfile(command.fullName(), command.phone(), command.address());
            return userPort.save(user);
        });
    }

    @Override
    public User updateAvatar(UUID userId, String avatarUrl) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            User user = userPort.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
            user.updateAvatarUrl(avatarUrl);
            return userPort.save(user);
        });
    }
}
