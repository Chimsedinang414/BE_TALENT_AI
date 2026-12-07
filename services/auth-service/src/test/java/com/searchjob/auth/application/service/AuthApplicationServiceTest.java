package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.LoginCommand;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.UpdateMeCommand;
import com.searchjob.auth.application.port.out.PasswordHasherPort;
import com.searchjob.auth.application.port.out.LoginAttemptPort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.AccountDisabledException;
import com.searchjob.auth.domain.exception.AuthSecurityStateUnavailableException;
import com.searchjob.auth.domain.exception.EmailAlreadyExistsException;
import com.searchjob.auth.domain.exception.InvalidCredentialsException;
import com.searchjob.auth.domain.exception.RefreshTokenInvalidException;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.domain.service.TokenHashUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthApplicationServiceTest {

    private InMemoryUserPort userPort;
    private InMemoryRolePort rolePort;
    private InMemoryRefreshTokenPort refreshTokenPort;
    private StubPasswordHasher passwordHasherPort;
    private StubTokenProvider tokenProviderPort;
    private RecordingTokenRevocation tokenRevocationPort;
    private InMemoryLoginAttemptPort loginAttemptPort;
    private AuthApplicationService authService;

    @BeforeEach
    void setUp() {
        userPort = new InMemoryUserPort();
        rolePort = new InMemoryRolePort();
        refreshTokenPort = new InMemoryRefreshTokenPort();
        passwordHasherPort = new StubPasswordHasher();
        tokenProviderPort = new StubTokenProvider();
        tokenRevocationPort = new RecordingTokenRevocation();
        loginAttemptPort = new InMemoryLoginAttemptPort();

        authService = new AuthApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                passwordHasherPort,
                tokenProviderPort,
                tokenRevocationPort,
                new DirectTransactionPort(),
                loginAttemptPort
        );
    }

    @Test
    @DisplayName("Should register user, normalize email, hash password, and store hashed refresh token")
    void should_registerAndIssueTokens_when_validCommand() {
        AuthResult result = authService.register(new RegisterCommand(
                "  Alice.Candidate@Example.COM ",
                "Password@123",
                " Alice ",
                RoleName.RECRUITER
        ));

        assertThat(result.user().getId()).isNotNull();
        assertThat(result.user().getEmail()).isEqualTo("alice.candidate@example.com");
        assertThat(result.user().getDisplayName()).isEqualTo("Alice");
        assertThat(result.user().extractRoleNames()).containsExactly("RECRUITER");
        assertThat(result.tokens().accessToken()).startsWith("access-");
        assertThat(result.tokens().refreshToken()).startsWith("refresh-");
        assertThat(result.tokens().tokenType()).isEqualTo("Bearer");

        String expectedHash = TokenHashUtils.sha256Hex(result.tokens().refreshToken());
        assertThat(refreshTokenPort.findByTokenHash(expectedHash)).isPresent();
    }

    @Test
    @DisplayName("Should sanitize self-assigned ADMIN role down to CANDIDATE on registration")
    void should_sanitizeAdminRoleToCandidate_when_registering() {
        AuthResult result = authService.register(new RegisterCommand(
                "sneaky@example.com",
                "Password@123",
                "Sneaky User",
                RoleName.ADMIN
        ));

        assertThat(result.user().extractRoleNames()).containsExactly("CANDIDATE");
    }

    @Test
    @DisplayName("Should reject duplicate email during registration")
    void should_throwEmailAlreadyExists_when_emailTaken() {
        authService.register(new RegisterCommand("dup@example.com", "Password@123", "First", RoleName.CANDIDATE));

        assertThatThrownBy(() -> authService.register(
                new RegisterCommand("DUP@example.com", "Password@123", "Second", RoleName.CANDIDATE)))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    @DisplayName("Should login active local user with matching password")
    void should_loginSuccessfully_when_credentialsMatch() {
        authService.register(new RegisterCommand("bob@example.com", "Secret@123", "Bob", RoleName.CANDIDATE));

        AuthResult loginResult = authService.login(new LoginCommand("  BOB@example.com ", "Secret@123"));

        assertThat(loginResult.user().getEmail()).isEqualTo("bob@example.com");
        assertThat(loginResult.tokens().accessToken()).isNotBlank();
    }

    @Test
    @DisplayName("Should reject login with wrong password")
    void should_throwInvalidCredentials_when_passwordWrong() {
        authService.register(new RegisterCommand("bob@example.com", "Secret@123", "Bob", RoleName.CANDIDATE));

        assertThatThrownBy(() -> authService.login(new LoginCommand("bob@example.com", "Wrong@123")))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("Should fail login when shared lock state is unavailable")
    void should_failClosed_when_loginLockStateIsUnavailable() {
        LoginAttemptPort unavailableLoginAttempts = new LoginAttemptPort() {
            @Override
            public boolean isLocked(String email, String clientIp) {
                throw new AuthSecurityStateUnavailableException("check login lock");
            }

            @Override
            public void recordFailedAttempt(String email, String clientIp) {}

            @Override
            public void clearFailedAttempts(String email, String clientIp) {}
        };
        AuthApplicationService service = new AuthApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                passwordHasherPort,
                tokenProviderPort,
                tokenRevocationPort,
                new DirectTransactionPort(),
                unavailableLoginAttempts
        );

        assertThatThrownBy(() -> service.login(new LoginCommand("user@example.com", "Secret@123")))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("Should reject AuthApplicationService construction when LoginAttemptPort is null")
    void should_requireNonNullLoginAttemptPort() {
        assertThatThrownBy(() -> new AuthApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                passwordHasherPort,
                tokenProviderPort,
                tokenRevocationPort,
                new DirectTransactionPort(),
                null
        )).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("Should lock attacker IP+email pair after 5 failures without blocking clean IP (anti-DoS)")
    void should_lockOnlyAttackerIpPair_when_failedAttemptsExceedThreshold() {
        authService.register(new RegisterCommand("victim@example.com", "Secret@123", "Victim", RoleName.CANDIDATE));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> authService.login(
                    new LoginCommand("victim@example.com", "Wrong@123", "198.51.100.10")))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        assertThatThrownBy(() -> authService.login(
                new LoginCommand("victim@example.com", "Wrong@123", "198.51.100.10")))
                .isInstanceOf(AccountDisabledException.class);

        // Victim logging in from a clean IP is still allowed
        AuthResult cleanLogin = authService.login(
                new LoginCommand("victim@example.com", "Secret@123", "203.0.113.99"));
        assertThat(cleanLogin.tokens().accessToken()).isNotBlank();
    }

    @Test
    @DisplayName("Should reject login for disabled account only after password verification")
    void should_throwAccountDisabled_when_userDisabled() {
        AuthResult registered = authService.register(
                new RegisterCommand("locked@example.com", "Secret@123", "Locked", RoleName.CANDIDATE));
        User stored = userPort.findById(registered.user().getId()).orElseThrow();
        stored.setStatus(UserStatus.DISABLED);
        userPort.save(stored);

        // Wrong password must return InvalidCredentialsException so lock status is not leaked
        assertThatThrownBy(() -> authService.login(new LoginCommand("locked@example.com", "Wrong@123")))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThatThrownBy(() -> authService.login(new LoginCommand("locked@example.com", "Secret@123")))
                .isInstanceOf(AccountDisabledException.class);
    }

    @Test
    @DisplayName("Should reject login for deleted account")
    void should_throwAccountDisabled_when_userDeleted() {
        AuthResult registered = authService.register(
                new RegisterCommand("deleted@example.com", "Secret@123", "Deleted", RoleName.CANDIDATE));
        User stored = userPort.findById(registered.user().getId()).orElseThrow();
        stored.markDeleted(Instant.now());
        userPort.save(stored);

        assertThatThrownBy(() -> authService.login(new LoginCommand("deleted@example.com", "Secret@123")))
                .isInstanceOf(AccountDisabledException.class);
    }

    @Test
    @DisplayName("Should prompt social login when local account has null passwordHash")
    void should_throwInvalidCredentials_when_socialOnlyUserLogsInWithPassword() {
        Role candidateRole = rolePort.save(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of()));
        userPort.save(User.registerSocial("social@example.com", "Social", null, candidateRole));

        assertThatThrownBy(() -> authService.login(new LoginCommand("social@example.com", "Any@123")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessageContaining("social provider");
    }

    @Test
    @DisplayName("Should rotate refresh token cleanly and revoke old token")
    void should_rotateRefreshToken_when_valid() {
        AuthResult registered = authService.register(
                new RegisterCommand("rot@example.com", "Secret@123", "Rotator", RoleName.CANDIDATE));
        String firstRefresh = registered.tokens().refreshToken();

        TokenPair rotated = authService.refreshToken(firstRefresh);

        assertThat(rotated.refreshToken()).isNotEqualTo(firstRefresh);
        RefreshToken oldStored = refreshTokenPort.findByTokenHash(TokenHashUtils.sha256Hex(firstRefresh)).orElseThrow();
        assertThat(oldStored.isRevoked()).isTrue();
        assertThat(refreshTokenPort.findByTokenHash(TokenHashUtils.sha256Hex(rotated.refreshToken()))).isPresent();
    }

    @Test
    @DisplayName("Should revoke all user refresh tokens when revoked refresh token is replayed")
    void should_revokeAllUserTokens_when_reusedRevokedToken() {
        AuthResult registered = authService.register(
                new RegisterCommand("replay@example.com", "Secret@123", "Replay", RoleName.CANDIDATE));
        String firstRefresh = registered.tokens().refreshToken();
        TokenPair rotated = authService.refreshToken(firstRefresh);

        assertThatThrownBy(() -> authService.refreshToken(firstRefresh))
                .isInstanceOf(RefreshTokenInvalidException.class)
                .hasMessageContaining("revoked");

        RefreshToken secondStored = refreshTokenPort
                .findByTokenHash(TokenHashUtils.sha256Hex(rotated.refreshToken())).orElseThrow();
        assertThat(secondStored.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("Should reject expired or invalid refresh token")
    void should_throwRefreshTokenInvalid_when_tokenInvalidOrExpired() {
        tokenProviderPort.nextValid = false;
        assertThatThrownBy(() -> authService.refreshToken("bad-token"))
                .isInstanceOf(RefreshTokenInvalidException.class);

        tokenProviderPort.nextValid = true;
        UUID userId = UUID.randomUUID();
        String rawExpired = "expired-refresh-token";
        refreshTokenPort.save(RefreshToken.issueForUser(
                userId, TokenHashUtils.sha256Hex(rawExpired), Instant.now().minusSeconds(60)));

        assertThatThrownBy(() -> authService.refreshToken(rawExpired))
                .isInstanceOf(RefreshTokenInvalidException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("Should blacklist access token JTI and revoke refresh token on logout")
    void should_blacklistAccessAndRevokeRefresh_when_logout() {
        AuthResult registered = authService.register(
                new RegisterCommand("out@example.com", "Secret@123", "Out", RoleName.CANDIDATE));

        authService.logout(registered.tokens().refreshToken(), registered.tokens().accessToken());

        assertThat(tokenRevocationPort.blacklistedJtis).containsExactly("jti-" + registered.tokens().accessToken());
        RefreshToken revoked = refreshTokenPort
                .findByTokenHash(TokenHashUtils.sha256Hex(registered.tokens().refreshToken())).orElseThrow();
        assertThat(revoked.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("Should still revoke refresh token on logout even when access token parsing fails")
    void should_stillRevokeRefresh_when_accessTokenInvalidOnLogout() {
        AuthResult registered = authService.register(
                new RegisterCommand("out2@example.com", "Secret@123", "Out2", RoleName.CANDIDATE));
        tokenProviderPort.throwOnGetJti = true;

        authService.logout(registered.tokens().refreshToken(), "malformed-jwt");

        assertThat(tokenRevocationPort.blacklistedJtis).isEmpty();
        RefreshToken revoked = refreshTokenPort
                .findByTokenHash(TokenHashUtils.sha256Hex(registered.tokens().refreshToken())).orElseThrow();
        assertThat(revoked.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("Should revoke refresh token and report failure when access-token revocation is unavailable")
    void should_revokeRefreshAndFailLogout_when_accessTokenRevocationIsUnavailable() {
        AuthResult registered = authService.register(
                new RegisterCommand("out3@example.com", "Secret@123", "Out3", RoleName.CANDIDATE));
        tokenRevocationPort.failOnBlacklist = true;

        assertThatThrownBy(() ->
                authService.logout(registered.tokens().refreshToken(), registered.tokens().accessToken()))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);

        RefreshToken unchanged = refreshTokenPort
                .findByTokenHash(TokenHashUtils.sha256Hex(registered.tokens().refreshToken())).orElseThrow();
        assertThat(unchanged.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("Should fetch and persist updated user profile")
    void should_getAndUpdateProfile_when_userExists() {
        AuthResult registered = authService.register(
                new RegisterCommand("me@example.com", "Secret@123", "Old Name", RoleName.CANDIDATE));
        UUID userId = registered.user().getId();

        User fetched = authService.getProfile(userId);
        assertThat(fetched.getDisplayName()).isEqualTo("Old Name");

        User updated = authService.updateProfile(userId, new UpdateMeCommand("  New Name ", " 0901234567 ", "   "));
        assertThat(updated.getDisplayName()).isEqualTo("New Name");
        assertThat(updated.getPhone()).isEqualTo("0901234567");
        assertThat(updated.getAddress()).isNull();
        assertThat(userPort.findById(userId).orElseThrow().getDisplayName()).isEqualTo("New Name");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when profile user does not exist")
    void should_throwResourceNotFound_when_profileUserMissing() {
        UUID missingId = UUID.randomUUID();
        assertThatThrownBy(() -> authService.getProfile(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> authService.updateProfile(missingId, new UpdateMeCommand("A", null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should update and clear user avatarUrl")
    void should_updateAndClearAvatarUrl() {
        AuthResult registered = authService.register(
                new RegisterCommand("avatar@example.com", "Secret@123", "Avatar User", RoleName.CANDIDATE));
        UUID userId = registered.user().getId();

        User updated = authService.updateAvatar(userId, " https://cdn.example.com/avatar.png ");
        assertThat(updated.getAvatarUrl()).isEqualTo("https://cdn.example.com/avatar.png");

        User cleared = authService.updateAvatar(userId, "   ");
        assertThat(cleared.getAvatarUrl()).isNull();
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

    private static final class InMemoryRolePort implements RolePersistencePort {
        private final Map<RoleName, Role> roles = new HashMap<>();
        private long nextId = 1L;

        @Override
        public Optional<Role> findByName(RoleName name) {
            return Optional.ofNullable(roles.get(name));
        }

        @Override
        public Role save(Role role) {
            if (role.getId() == null) {
                role.setId(nextId++);
            }
            roles.put(role.getName(), role);
            return role;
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

    private static final class StubTokenProvider implements TokenProviderPort {
        private int counter = 0;
        private boolean nextValid = true;
        private boolean throwOnGetJti = false;

        @Override
        public String generateAccessToken(UUID userId, String email, String displayName,
                                          Collection<String> roles, Collection<String> permissions) {
            return "access-" + (++counter) + "-" + userId;
        }

        @Override
        public String generateRefreshToken(UUID userId) {
            return "refresh-" + (++counter) + "-" + userId;
        }

        @Override
        public boolean validateToken(String token) {
            return nextValid;
        }

        @Override
        public String getJtiFromToken(String token) {
            if (throwOnGetJti) {
                throw new IllegalArgumentException("Malformed token");
            }
            return "jti-" + token;
        }

        @Override
        public long getAccessTokenExpirationSeconds() {
            return 900L;
        }

        @Override
        public long getRefreshTokenExpirationMs() {
            return 604_800_000L;
        }
    }

    private static final class RecordingTokenRevocation implements TokenRevocationPort {
        private final List<String> blacklistedJtis = new ArrayList<>();
        private boolean failOnBlacklist;

        @Override
        public void blacklistToken(String jti, long ttlSeconds) {
            if (failOnBlacklist) {
                throw new AuthSecurityStateUnavailableException("blacklist access token");
            }
            blacklistedJtis.add(jti);
        }

        @Override
        public void blacklistUser(UUID userId, long ttlSeconds) {
            blacklistedJtis.add("user:" + userId);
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

    private static final class InMemoryLoginAttemptPort implements LoginAttemptPort {
        private final Map<String, Integer> attempts = new HashMap<>();
        private final Map<String, Boolean> locked = new HashMap<>();

        private static String key(String email, String clientIp) {
            return (email == null ? "" : email) + "|" + (clientIp == null ? "" : clientIp);
        }

        @Override
        public boolean isLocked(String email, String clientIp) {
            return Boolean.TRUE.equals(locked.get(key(email, clientIp)));
        }

        @Override
        public void recordFailedAttempt(String email, String clientIp) {
            String k = key(email, clientIp);
            int next = attempts.getOrDefault(k, 0) + 1;
            attempts.put(k, next);
            if (next >= 5) {
                locked.put(k, true);
                attempts.remove(k);
            }
        }

        @Override
        public void clearFailedAttempts(String email, String clientIp) {
            String k = key(email, clientIp);
            attempts.remove(k);
            locked.remove(k);
        }
    }
}
