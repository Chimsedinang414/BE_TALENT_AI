package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.SocialLoginCommand;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.SocialAccountPersistencePort;
import com.searchjob.auth.application.port.out.SocialTokenVerifierPort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.AccountDisabledException;
import com.searchjob.auth.domain.exception.SocialAuthException;
import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.SocialAccount;
import com.searchjob.auth.domain.model.SocialUserProfile;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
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

class SocialAuthApplicationServiceTest {

    private InMemorySocialAccountPort socialAccountPort;
    private InMemoryUserPort userPort;
    private InMemoryRolePort rolePort;
    private InMemoryRefreshTokenPort refreshTokenPort;
    private StubSocialVerifier googleVerifier;
    private SocialAuthApplicationService socialAuthService;

    @BeforeEach
    void setUp() {
        socialAccountPort = new InMemorySocialAccountPort();
        userPort = new InMemoryUserPort();
        rolePort = new InMemoryRolePort();
        refreshTokenPort = new InMemoryRefreshTokenPort();
        googleVerifier = new StubSocialVerifier(AuthProvider.GOOGLE);

        socialAuthService = new SocialAuthApplicationService(
                List.of(googleVerifier),
                socialAccountPort,
                userPort,
                rolePort,
                refreshTokenPort,
                new StubTokenProvider(),
                new DirectTransactionPort()
        );
    }

    @Test
    @DisplayName("Should authenticate existing linked user and backfill missing avatar URL")
    void should_loginExistingLinkedUser_when_socialAccountLinked() {
        Role role = rolePort.save(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of()));
        User existing = userPort.save(User.registerSocial("linked@example.com", "Linked", null, role));
        socialAccountPort.save(SocialAccount.link(existing.getId(), AuthProvider.GOOGLE, "google-sub-1"));

        googleVerifier.nextProfile = new SocialUserProfile(
                AuthProvider.GOOGLE, "google-sub-1", "linked@example.com", "Linked", "https://cdn/avatar.png", true);

        AuthResult result = socialAuthService.loginWithSocial(
                new SocialLoginCommand(AuthProvider.GOOGLE, "valid-id-token", null));

        assertThat(result.user().getId()).isEqualTo(existing.getId());
        assertThat(result.user().getAvatarUrl()).isEqualTo("https://cdn/avatar.png");
        assertThat(result.tokens().accessToken()).isNotBlank();
    }

    @Test
    @DisplayName("Should reject social login when linked account is disabled")
    void should_throwAccountDisabled_when_linkedUserDisabled() {
        Role role = rolePort.save(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of()));
        User disabled = User.registerSocial("locked@example.com", "Locked", null, role);
        disabled.setStatus(UserStatus.DISABLED);
        disabled = userPort.save(disabled);
        socialAccountPort.save(SocialAccount.link(disabled.getId(), AuthProvider.GOOGLE, "google-locked"));

        googleVerifier.nextProfile = new SocialUserProfile(
                AuthProvider.GOOGLE, "google-locked", "locked@example.com", "Locked", null, true);

        assertThatThrownBy(() -> socialAuthService.loginWithSocial(
                new SocialLoginCommand(AuthProvider.GOOGLE, "valid-token", null)))
                .isInstanceOf(AccountDisabledException.class);
    }

    @Test
    @DisplayName("Should link social account and verify email when matching local email exists")
    void should_linkSocialAccountAndVerifyEmail_when_localEmailMatches() {
        Role role = rolePort.save(new Role(1L, RoleName.RECRUITER, "Recruiter", Set.of()));
        User localUser = userPort.save(User.registerLocal("local@example.com", "hashed", "Local", role));
        assertThat(localUser.isEmailVerified()).isFalse();

        googleVerifier.nextProfile = new SocialUserProfile(
                AuthProvider.GOOGLE, "google-sub-link", "local@example.com", "Local", "https://cdn/pic.jpg", true);

        AuthResult result = socialAuthService.loginWithSocial(
                new SocialLoginCommand(AuthProvider.GOOGLE, "valid-token", RoleName.CANDIDATE));

        assertThat(result.user().getId()).isEqualTo(localUser.getId());
        assertThat(result.user().isEmailVerified()).isTrue();
        assertThat(result.user().getAvatarUrl()).isEqualTo("https://cdn/pic.jpg");
        assertThat(socialAccountPort.existsByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-sub-link")).isTrue();
    }

    @Test
    @DisplayName("Should register brand-new social user and sanitize ADMIN role to CANDIDATE")
    void should_createNewUserAndLinkSocial_when_noExistingAccount() {
        googleVerifier.nextProfile = new SocialUserProfile(
                AuthProvider.GOOGLE, "google-new-1", "brandnew@example.com", "Brand New", "https://cdn/new.png", true);

        AuthResult result = socialAuthService.loginWithSocial(
                new SocialLoginCommand(AuthProvider.GOOGLE, "valid-token", RoleName.ADMIN));

        assertThat(result.user().getId()).isNotNull();
        assertThat(result.user().getEmail()).isEqualTo("brandnew@example.com");
        assertThat(result.user().isEmailVerified()).isTrue();
        assertThat(result.user().extractRoleNames()).containsExactly("CANDIDATE");
        assertThat(socialAccountPort.existsByProviderAndProviderUserId(AuthProvider.GOOGLE, "google-new-1")).isTrue();
    }

    @Test
    @DisplayName("Should reject unsupported social provider")
    void should_throwSocialAuthException_when_providerNotConfigured() {
        assertThatThrownBy(() -> socialAuthService.loginWithSocial(
                new SocialLoginCommand(AuthProvider.FACEBOOK, "fb-token", null)))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("Unsupported authentication provider");
    }

    private static final class StubSocialVerifier implements SocialTokenVerifierPort {
        private final AuthProvider provider;
        private SocialUserProfile nextProfile;

        private StubSocialVerifier(AuthProvider provider) {
            this.provider = provider;
        }

        @Override
        public AuthProvider getProvider() {
            return provider;
        }

        @Override
        public SocialUserProfile verify(String token) {
            return nextProfile;
        }
    }

    private static final class InMemorySocialAccountPort implements SocialAccountPersistencePort {
        private final Map<UUID, SocialAccount> accounts = new HashMap<>();

        @Override
        public Optional<SocialAccount> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId) {
            return accounts.values().stream()
                    .filter(a -> a.getProvider() == provider && providerUserId.equals(a.getProviderUserId()))
                    .findFirst();
        }

        @Override
        public boolean existsByProviderAndProviderUserId(AuthProvider provider, String providerUserId) {
            return findByProviderAndProviderUserId(provider, providerUserId).isPresent();
        }

        @Override
        public List<SocialAccount> findAllByUserId(UUID userId) {
            return accounts.values().stream().filter(a -> userId.equals(a.getUserId())).toList();
        }

        @Override
        public SocialAccount save(SocialAccount socialAccount) {
            if (socialAccount.getId() == null) {
                socialAccount.setId(UUID.randomUUID());
            }
            accounts.put(socialAccount.getId(), socialAccount);
            return socialAccount;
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

    private static final class StubTokenProvider implements TokenProviderPort {
        private int seq = 0;

        @Override
        public String generateAccessToken(UUID userId, String email, String displayName,
                                          Collection<String> roles, Collection<String> permissions) {
            return "access-" + (++seq);
        }

        @Override
        public String generateRefreshToken(UUID userId) {
            return "refresh-" + (++seq);
        }

        @Override
        public boolean validateToken(String token) {
            return true;
        }

        @Override
        public String getJtiFromToken(String token) {
            return "jti";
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
