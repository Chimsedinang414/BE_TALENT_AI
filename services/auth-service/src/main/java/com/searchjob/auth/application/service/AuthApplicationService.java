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
import com.searchjob.auth.domain.service.EmailNormalizer;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Objects;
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
            TransactionPort transactionPort,
            LoginAttemptPort loginAttemptPort) {
        this.userPort = Objects.requireNonNull(userPort, "userPort must not be null");
        this.refreshTokenPort = Objects.requireNonNull(refreshTokenPort, "refreshTokenPort must not be null");
        this.passwordHasherPort = Objects.requireNonNull(passwordHasherPort, "passwordHasherPort must not be null");
        this.tokenProviderPort = Objects.requireNonNull(tokenProviderPort, "tokenProviderPort must not be null");
        this.tokenRevocationPort = Objects.requireNonNull(tokenRevocationPort, "tokenRevocationPort must not be null");
        this.transactionPort = transactionPort;
        this.loginAttemptPort = Objects.requireNonNull(loginAttemptPort, "loginAttemptPort must not be null");
        this.sessionIssuer = new TokenSessionIssuer(tokenProviderPort, refreshTokenPort, rolePort);
    }

    @Override
    public AuthResult register(RegisterCommand command) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            String normalizedEmail = EmailNormalizer.canonicalize(command.email());
            if (userPort.existsByEmail(normalizedEmail)) {
                throw new EmailAlreadyExistsException("An account with email " + normalizedEmail + " already exists");
            }

            Role role = sessionIssuer.resolveOrCreateRegistrationRole(command.role());
            String passwordHash = passwordHasherPort.encode(command.password());
            User savedUser = userPort.save(User.registerLocal(normalizedEmail, passwordHash, command.displayName(), role));

            log.info("[Registration] New user registered successfully: id={}, email={}",
                    savedUser.getId(), EmailNormalizer.mask(savedUser.getEmail()));

            return new AuthResult(savedUser, sessionIssuer.issueAndStoreTokens(savedUser));
        });
    }

    @Override
    public AuthResult login(LoginCommand command) {
        String email = EmailNormalizer.canonicalize(command.email());
        String clientIp = normalizeIp(command.clientIp());
        if (loginAttemptPort.isLocked(email, clientIp)) {
            throw new AccountDisabledException(
                    "Account temporarily locked due to too many failed login attempts. Please try again later.");
        }

        return TransactionSupport.inTransaction(transactionPort, () -> {
            User user = email != null ? userPort.findByEmail(email).orElse(null) : null;
            if (user == null) {
                recordFailedAttemptAndThrowIfLocked(email, clientIp);
                throw new InvalidCredentialsException("Invalid email or password");
            }

            if (user.getPasswordHash() == null) {
                recordFailedAttemptAndThrowIfLocked(email, clientIp);
                throw new InvalidCredentialsException(
                        "Account was registered using a social provider. Please sign in with Google or Facebook, or reset your password.");
            }
            if (!passwordHasherPort.matches(command.password(), user.getPasswordHash())) {
                recordFailedAttemptAndThrowIfLocked(email, clientIp);
                throw new InvalidCredentialsException("Invalid email or password");
            }

            // Check lock/disabled status only after password verification to avoid leaking account status.
            user.assertActive("Your account has been disabled");

            loginAttemptPort.clearFailedAttempts(email, clientIp);
            log.info("[Login] User authenticated successfully: id={}, email={}",
                    user.getId(), EmailNormalizer.mask(user.getEmail()));
            return new AuthResult(user, sessionIssuer.issueAndStoreTokens(user));
        });
    }

    private void recordFailedAttemptAndThrowIfLocked(String email, String clientIp) {
        loginAttemptPort.recordFailedAttempt(email, clientIp);
        if (loginAttemptPort.isLocked(email, clientIp)) {
            throw new AccountDisabledException(
                    "Account temporarily locked due to too many failed login attempts. Please try again later.");
        }
    }

    private static String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return null;
        }
        return clientIp.trim();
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
        String accessTokenJti = null;
        if (rawAccessToken != null && !rawAccessToken.isBlank()) {
            try {
                accessTokenJti = tokenProviderPort.getJtiFromToken(rawAccessToken);
            } catch (RuntimeException e) {
                log.warn("[Logout] Access token could not be parsed; continuing with refresh-token revocation");
            }
        }

        TransactionSupport.runInTransaction(transactionPort, () -> {
            if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
                String tokenHash = TokenHashUtils.sha256Hex(rawRefreshToken);
                refreshTokenPort.findByTokenHash(tokenHash).ifPresent(token -> {
                    token.revoke(Instant.now());
                    refreshTokenPort.save(token);
                    log.info("[Logout] Refresh token revoked for user: {}", token.getUserId());
                });
            }
        });

        if (accessTokenJti != null && !accessTokenJti.isBlank()) {
            tokenRevocationPort.blacklistToken(
                    accessTokenJti,
                    tokenProviderPort.getAccessTokenExpirationSeconds()
            );
        }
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
