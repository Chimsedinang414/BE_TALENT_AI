package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.AdminUserDetailResult;
import com.searchjob.auth.application.port.in.AdminUserSearchQuery;
import com.searchjob.auth.application.port.in.LockUserResult;
import com.searchjob.auth.application.port.in.OwnedCompanySummary;
import com.searchjob.auth.application.port.out.AuthOutboxPersistencePort;
import com.searchjob.auth.application.port.out.CompanyOwnershipPort;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TokenRevocationPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserActionLogPersistencePort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.AuthDomainStatus;
import com.searchjob.auth.domain.exception.AuthException;
import com.searchjob.auth.domain.exception.AuthSecurityStateUnavailableException;
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;
import com.searchjob.auth.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminUserApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private InMemoryUserPort userPort;
    private InMemoryRolePort rolePort;
    private RecordingRefreshTokenPort refreshTokenPort;
    private RecordingTokenRevocationPort tokenRevocationPort;
    private StubTokenProviderPort tokenProviderPort;
    private InMemoryActionLogPort actionLogPort;
    private RecordingOutboxPort outboxPort;
    private StubCompanyOwnershipPort companyOwnershipPort;
    private AdminUserApplicationService service;

    private UUID adminId;
    private UUID targetId;
    private User adminUser;
    private User candidateUser;
    private Role candidateRole;
    private Role recruiterRole;
    private Role adminRole;

    @BeforeEach
    void setUp() {
        userPort = new InMemoryUserPort();
        rolePort = new InMemoryRolePort();
        refreshTokenPort = new RecordingRefreshTokenPort();
        tokenRevocationPort = new RecordingTokenRevocationPort();
        tokenProviderPort = new StubTokenProviderPort();
        actionLogPort = new InMemoryActionLogPort();
        outboxPort = new RecordingOutboxPort();
        companyOwnershipPort = new StubCompanyOwnershipPort();

        TransactionPort directTx = new TransactionPort() {
            @Override
            public <T> T inTransaction(Supplier<T> action) {
                return action.get();
            }

            @Override
            public <T> T inReadOnlyTransaction(Supplier<T> action) {
                return action.get();
            }
        };

        service = new AdminUserApplicationService(
                userPort,
                rolePort,
                refreshTokenPort,
                tokenRevocationPort,
                tokenProviderPort,
                actionLogPort,
                outboxPort,
                companyOwnershipPort,
                directTx,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        adminId = UUID.randomUUID();
        targetId = UUID.randomUUID();
        candidateRole = rolePort.save(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of()));
        recruiterRole = rolePort.save(new Role(2L, RoleName.RECRUITER, "Recruiter", Set.of()));
        adminRole = rolePort.save(new Role(3L, RoleName.ADMIN, "Admin", Set.of()));

        adminUser = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(adminRole), NOW, NOW);
        candidateUser = new User(targetId, "user@example.com", "hash", "Candidate", null, null, null,
                UserStatus.ACTIVE, true, Set.of(candidateRole), NOW, NOW);
        userPort.save(adminUser);
        userPort.save(candidateUser);
    }

    @Test
    @DisplayName("Should reject invalid sort field with INVALID_SORT")
    void should_throwInvalidSort_when_sortFieldNotWhitelisted() {
        AdminUserSearchQuery query = new AdminUserSearchQuery(null, null, null, null, 0, 20, "passwordHash,asc");

        assertThatThrownBy(() -> service.listUsers(query))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("INVALID_SORT");
    }

    @Test
    @DisplayName("Should reject search query shorter than 2 chars")
    void should_throwValidationFailed_when_queryTooShort() {
        AdminUserSearchQuery query = new AdminUserSearchQuery("a", null, null, null, 0, 20, null);

        assertThatThrownBy(() -> service.listUsers(query))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("VALIDATION_FAILED");
    }

    @Test
    @DisplayName("Should delegate valid listUsers query to UserPersistencePort")
    void should_listUsers_when_queryValid() {
        PagedResult<User> actual = service.listUsers(
                new AdminUserSearchQuery(" user ", RoleName.CANDIDATE, UserStatus.ACTIVE, false, 0, 20, "email,asc"));

        assertThat(actual.items()).hasSize(1);
        assertThat(actual.items().getFirst().getEmail()).isEqualTo("user@example.com");
    }

    @Test
    @DisplayName("Should lock user, revoke sessions, write action log and outbox")
    void should_lockUserAndRevokeSession_when_valid() {
        UUID companyId = UUID.randomUUID();
        companyOwnershipPort.ownedCompanies.put(targetId, List.of(companyId));

        LockUserResult result = service.lockUser(adminId, targetId, "Vi phạm quy định đăng tin");

        assertThat(result.user().getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(result.user().getLockedAt()).isEqualTo(NOW);
        assertThat(result.user().getLockedBy()).isEqualTo(adminId);
        assertThat(result.user().getTokensValidAfter()).isEqualTo(NOW);
        assertThat(result.ownedCompanyIds()).containsExactly(companyId);
        assertThat(result.ownedCompanies()).singleElement()
                .extracting(OwnedCompanySummary::id)
                .isEqualTo(companyId);

        assertThat(refreshTokenPort.revokedUsers).containsExactly(targetId);
        assertThat(tokenRevocationPort.revokedUserEpoch.get(targetId)).isEqualTo(NOW.getEpochSecond());
        assertThat(outboxPort.events).containsExactly("UserLocked:" + targetId);
        assertThat(actionLogPort.logs).hasSize(1);
        assertThat(actionLogPort.logs.getFirst().getAction()).isEqualTo(UserActionType.LOCK);
        assertThat(actionLogPort.logs.getFirst().getActorEmail()).isEqualTo("admin@talentai.me");
    }

    @Test
    @DisplayName("Should include ownedCompanies on recruiter detail and fall back cleanly when company-service is unavailable")
    void should_returnOwnedCompaniesForRecruiterDetail_withGracefulFallback() {
        User recruiter = new User(targetId, "rec@example.com", "hash", "Recruiter", null, null, null,
                UserStatus.ACTIVE, true, Set.of(recruiterRole), NOW, NOW);
        userPort.save(recruiter);
        UUID companyId = UUID.randomUUID();
        companyOwnershipPort.ownedSummaries.put(targetId, List.of(
                new OwnedCompanySummary(companyId, "Northstar Labs", "ACTIVE", "VERIFIED")));

        AdminUserDetailResult detail = service.getUserDetailWithCompanies(adminId, targetId);
        assertThat(detail.user().getId()).isEqualTo(targetId);
        assertThat(detail.ownedCompanies()).singleElement().satisfies(summary -> {
            assertThat(summary.id()).isEqualTo(companyId);
            assertThat(summary.name()).isEqualTo("Northstar Labs");
            assertThat(summary.status()).isEqualTo("ACTIVE");
            assertThat(summary.verificationStatus()).isEqualTo("VERIFIED");
        });

        companyOwnershipPort.failWithUpstreamUnavailable = true;
        AdminUserDetailResult degraded = service.getUserDetailWithCompanies(adminId, targetId);
        assertThat(degraded.user().getId()).isEqualTo(targetId);
        assertThat(degraded.ownedCompanies()).isEmpty();
    }

    @Test
    @DisplayName("Should skip company ownership lookup when viewing a non-recruiter user detail")
    void should_skipOwnershipLookup_when_userIsNotRecruiter() {
        companyOwnershipPort.failWithUpstreamUnavailable = true;

        AdminUserDetailResult detail = service.getUserDetailWithCompanies(adminId, targetId);

        assertThat(detail.user().getId()).isEqualTo(targetId);
        assertThat(detail.ownedCompanies()).isEmpty();
        assertThat(companyOwnershipPort.lookupCount).isZero();
    }

    @Test
    @DisplayName("Should forbid admin from locking their own account")
    void should_throwSelfActionForbidden_when_lockingSelf() {
        assertThatThrownBy(() -> service.lockUser(adminId, adminId, "Self lock test"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("SELF_ACTION_FORBIDDEN");
    }

    @Test
    @DisplayName("Should soft-delete user, revoke sessions, and write audit and outbox events")
    void should_deleteUser_when_valid() {
        service.deleteUser(adminId, targetId, "Policy violation");

        User deleted = userPort.findById(targetId).orElseThrow();
        assertThat(deleted.getStatus()).isEqualTo(UserStatus.DELETED);
        assertThat(deleted.getTokensValidAfter()).isEqualTo(NOW);
        assertThat(refreshTokenPort.revokedUsers).containsExactly(targetId);
        assertThat(tokenRevocationPort.revokedUserEpoch.get(targetId)).isEqualTo(NOW.getEpochSecond());
        assertThat(outboxPort.events).containsExactly("UserDeleted:" + targetId);
        assertThat(actionLogPort.logs).singleElement()
                .satisfies(log -> {
                    assertThat(log.getAction()).isEqualTo(UserActionType.ACCOUNT_DELETE);
                    assertThat(log.getOldValue()).containsEntry("status", "ACTIVE");
                    assertThat(log.getNewValue()).containsEntry("status", "DELETED");
                });
    }

    @Test
    @DisplayName("Should forbid deleting own account")
    void should_throwSelfActionForbidden_when_deletingSelf() {
        assertThatThrownBy(() -> service.deleteUser(adminId, adminId, "Self deletion"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("SELF_ACTION_FORBIDDEN");
    }

    @Test
    @DisplayName("Should prevent deleting the last active ADMIN")
    void should_throwLastAdminForbidden_when_deletingLastAdmin() {
        User onlyAdmin = new User(targetId, "admin2@talentai.me", "hash", "Admin 2", null, null, null,
                UserStatus.ACTIVE, true, Set.of(adminRole), NOW, NOW);
        userPort.save(onlyAdmin);
        userPort.activeAdminsOverride = 0L;

        assertThatThrownBy(() -> service.deleteUser(adminId, targetId, "Remove inactive admin"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("LAST_ADMIN_FORBIDDEN");

        assertThat(userPort.advisoryLockAcquired).isTrue();
        assertThat(userPort.findById(targetId).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("Should forbid locking an ADMIN account")
    void should_throwAdminLockForbidden_when_targetIsAdmin() {
        User otherAdmin = new User(targetId, "admin2@talentai.me", "hash", "Admin 2", null, null, null,
                UserStatus.ACTIVE, true, Set.of(adminRole), NOW, NOW);
        userPort.save(otherAdmin);

        assertThatThrownBy(() -> service.lockUser(adminId, targetId, "Try lock admin"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("ADMIN_LOCK_FORBIDDEN");
    }

    @Test
    @DisplayName("Should unlock a locked user and clear lock metadata")
    void should_unlockUser_when_locked() {
        candidateUser.lock(adminId, "Spam", NOW.minusSeconds(3600));
        userPort.save(candidateUser);

        User unlocked = service.unlockUser(adminId, targetId, "Verified again");

        assertThat(unlocked.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(unlocked.getLockedAt()).isNull();
        assertThat(unlocked.getLockedReason()).isNull();
        assertThat(outboxPort.events).containsExactly("UserUnlocked:" + targetId);
    }

    @Test
    @DisplayName("Should reject unlock when user is DISABLED without lockedAt")
    void should_throwAccountNotLocked_when_disabledWithoutLock() {
        candidateUser.setStatus(UserStatus.DISABLED);
        userPort.save(candidateUser);

        assertThatThrownBy(() -> service.unlockUser(adminId, targetId, "Unlock attempt"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("ACCOUNT_NOT_LOCKED");
    }

    @Test
    @DisplayName("Should prevent demoting the last active ADMIN")
    void should_throwLastAdminForbidden_when_demotingLastAdmin() {
        User onlyAdmin = new User(targetId, "admin2@talentai.me", "hash", "Admin 2", null, null, null,
                UserStatus.ACTIVE, true, Set.of(adminRole), NOW, NOW);
        userPort.save(onlyAdmin);
        userPort.activeAdminsOverride = 0L;

        assertThatThrownBy(() -> service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE), "Demote last"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("LAST_ADMIN_FORBIDDEN");

        assertThat(userPort.advisoryLockAcquired).isTrue();
    }

    @Test
    @DisplayName("Should block removing RECRUITER role when user owns a company")
    void should_throwUserOwnsCompany_when_removingRecruiterOfOwner() {
        User recruiter = new User(targetId, "rec@example.com", "hash", "Rec", null, null, null,
                UserStatus.ACTIVE, true, Set.of(recruiterRole), NOW, NOW);
        userPort.save(recruiter);
        UUID companyId = UUID.randomUUID();
        companyOwnershipPort.ownedCompanies.put(targetId, List.of(companyId));

        assertThatThrownBy(() -> service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE), "Remove recruiter"))
                .isInstanceOf(AuthException.class)
                .satisfies(ex -> {
                    AuthException authEx = (AuthException) ex;
                    assertThat(authEx.getErrorCode()).isEqualTo("USER_OWNS_COMPANY");
                    assertThat(authEx.getStatus()).isEqualTo(AuthDomainStatus.CONFLICT);
                });
    }

    @Test
    @DisplayName("Should fail-closed with UPSTREAM_UNAVAILABLE when company-service fails during RECRUITER removal")
    void should_throwUpstreamUnavailable_when_companyServiceFailsOnRecruiterRemoval() {
        User recruiter = new User(targetId, "rec@example.com", "hash", "Rec", null, null, null,
                UserStatus.ACTIVE, true, Set.of(recruiterRole), NOW, NOW);
        userPort.save(recruiter);
        companyOwnershipPort.failWithUpstreamUnavailable = true;

        assertThatThrownBy(() -> service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE), "Remove recruiter"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("UPSTREAM_UNAVAILABLE");

        assertThat(userPort.findById(targetId).orElseThrow().hasRole(RoleName.RECRUITER)).isTrue();
    }

    @Test
    @DisplayName("Should update user roles, revoke sessions, and write log")
    void should_updateUserRoles_when_valid() {
        User updated = service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE, RoleName.ADMIN), "Promote to admin");

        assertThat(updated.extractRoleNames()).containsExactlyInAnyOrder("CANDIDATE", "ADMIN");
        assertThat(updated.getTokensValidAfter()).isEqualTo(NOW);
        assertThat(refreshTokenPort.revokedUsers).containsExactly(targetId);
        assertThat(tokenRevocationPort.revokedUserEpoch.get(targetId)).isEqualTo(NOW.getEpochSecond());
        assertThat(outboxPort.events).containsExactly("UserRolesChanged:" + targetId);
    }

    @Test
    @DisplayName("Should fail closed when access-token revocation cannot be published")
    void should_failRoleUpdate_whenTokenRevocationIsUnavailable() {
        tokenRevocationPort.failRevocation = true;

        assertThatThrownBy(() ->
                service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE, RoleName.ADMIN), "Promote to admin"))
                .isInstanceOf(AuthSecurityStateUnavailableException.class);
    }

    @Test
    @DisplayName("Should forbid admin from removing ADMIN role from their own account")
    void should_throwSelfDemoteForbidden_when_demotingSelf() {
        assertThatThrownBy(() -> service.updateUserRoles(adminId, adminId, Set.of(RoleName.CANDIDATE), "Self demote"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("SELF_DEMOTE_FORBIDDEN");
    }

    @Test
    @DisplayName("Should return ROLES_UNCHANGED when requested roles match current roles")
    void should_throwRolesUnchanged_when_rolesIdentical() {
        assertThatThrownBy(() -> service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE), "Same roles"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("ROLES_UNCHANGED");
    }

    @Test
    @DisplayName("Should throw USER_NOT_FOUND when inspecting non-existent user detail or history")
    void should_throwUserNotFound_when_userMissing() {
        UUID missingId = UUID.randomUUID();

        assertThatThrownBy(() -> service.getUserDetail(adminId, missingId))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("USER_NOT_FOUND");

        assertThatThrownBy(() -> service.getUserHistory(missingId, null, 0, 20))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("USER_NOT_FOUND");
    }

    @Test
    @DisplayName("Should reject in-flight role change when actor no longer holds active ADMIN in DB (cross-demote)")
    void should_throwForbidden_when_actorWasDemotedInDb() {
        User otherAdmin = new User(targetId, "admin2@talentai.me", "hash", "Admin 2", null, null, null,
                UserStatus.ACTIVE, true, Set.of(adminRole), NOW, NOW);
        userPort.save(otherAdmin);

        // Simulate actor having just been demoted by another admin before this tx acquired lock
        adminUser.setRoles(Set.of(candidateRole));
        userPort.save(adminUser);

        assertThatThrownBy(() -> service.updateUserRoles(adminId, targetId, Set.of(RoleName.CANDIDATE), "Cross demote"))
                .isInstanceOf(AuthException.class)
                .extracting(e -> ((AuthException) e).getErrorCode())
                .isEqualTo("FORBIDDEN");
    }

    @Test
    @DisplayName("Should keep pre-lock tokens revoked even after unlock while allowing post-unlock tokens")
    void should_keepOldTokenRevokedAfterUnlock_andAllowNewerToken() {
        Instant issuedBeforeLock = NOW.minusSeconds(10);
        Instant issuedAfterLock = NOW.plusSeconds(10);

        service.lockUser(adminId, targetId, "Temporary lock");
        service.unlockUser(adminId, targetId, "Unlocked after review");

        User afterUnlock = userPort.findById(targetId).orElseThrow();
        assertThat(afterUnlock.isTokenRevoked(issuedBeforeLock)).isTrue();
        assertThat(afterUnlock.isTokenRevoked(NOW)).isTrue();
        assertThat(afterUnlock.isTokenRevoked(issuedAfterLock)).isFalse();
    }

    static class InMemoryUserPort implements UserPersistencePort {
        final Map<UUID, User> byId = new HashMap<>();
        Long activeAdminsOverride;
        boolean advisoryLockAcquired;

        @Override
        public Optional<User> findByEmail(String email) {
            return byId.values().stream().filter(u -> u.getEmail().equals(email)).findFirst();
        }

        @Override
        public boolean existsByEmail(String email) {
            return findByEmail(email).isPresent();
        }

        @Override
        public Optional<User> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public User save(User user) {
            byId.put(user.getId(), user);
            return user;
        }

        @Override
        public PagedResult<User> searchUsers(String q, RoleName role, UserStatus status, Boolean locked,
                                             int page, int size, String sortField, boolean ascending) {
            List<User> matched = byId.values().stream()
                    .filter(u -> q == null || u.getEmail().contains(q.toLowerCase()) || u.getDisplayName().toLowerCase().contains(q.toLowerCase()))
                    .filter(u -> role == null || u.hasRole(role))
                    .filter(u -> status == null || u.getStatus() == status)
                    .filter(u -> locked == null || u.isLocked() == locked)
                    .toList();
            return new PagedResult<>(matched, page, size, matched.size(), 1);
        }

        @Override
        public long countActiveAdminsExcluding(UUID excludedUserId) {
            if (activeAdminsOverride != null) {
                return activeAdminsOverride;
            }
            return byId.values().stream()
                    .filter(u -> !u.getId().equals(excludedUserId))
                    .filter(u -> u.getStatus() == UserStatus.ACTIVE && u.hasRole(RoleName.ADMIN))
                    .count();
        }

        @Override
        public void acquireAdminSetAdvisoryLock() {
            advisoryLockAcquired = true;
        }
    }

    static class InMemoryRolePort implements RolePersistencePort {
        final Map<RoleName, Role> roles = new HashMap<>();

        @Override
        public Optional<Role> findByName(RoleName name) {
            return Optional.ofNullable(roles.get(name));
        }

        @Override
        public Role save(Role role) {
            roles.put(role.getName(), role);
            return role;
        }
    }

    static class RecordingRefreshTokenPort implements RefreshTokenPersistencePort {
        final List<UUID> revokedUsers = new ArrayList<>();

        @Override
        public Optional<RefreshToken> findByTokenHash(String tokenHash) {
            return Optional.empty();
        }

        @Override
        public RefreshToken save(RefreshToken refreshToken) {
            return refreshToken;
        }

        @Override
        public void revokeAllByUserId(UUID userId) {
            revokedUsers.add(userId);
        }
    }

    static class RecordingTokenRevocationPort implements TokenRevocationPort {
        final Map<UUID, Long> revokedUserEpoch = new HashMap<>();
        boolean failRevocation;

        @Override
        public void blacklistToken(String jti, long ttlSeconds) {}

        @Override
        public void blacklistUser(UUID userId, long ttlSeconds) {}

        @Override
        public void revokeUserTokensAfter(UUID userId, Instant validAfter, long ttlSeconds) {
            if (failRevocation) {
                throw new AuthSecurityStateUnavailableException("revoke user tokens");
            }
            revokedUserEpoch.put(userId, validAfter.getEpochSecond());
        }
    }

    static class StubTokenProviderPort implements TokenProviderPort {
        @Override
        public String generateAccessToken(UUID userId, String email, String displayName,
                                          java.util.Collection<String> roles, java.util.Collection<String> permissions) {
            return "access";
        }

        @Override
        public String generateRefreshToken(UUID userId) {
            return "refresh";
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
            return 604800000L;
        }
    }

    static class InMemoryActionLogPort implements UserActionLogPersistencePort {
        final List<UserActionLog> logs = new ArrayList<>();

        @Override
        public UserActionLog save(UserActionLog log) {
            logs.add(log);
            return log;
        }

        @Override
        public PagedResult<UserActionLog> findByUserId(UUID userId, UserActionType action, int page, int size) {
            List<UserActionLog> filtered = logs.stream()
                    .filter(l -> l.getUserId().equals(userId))
                    .filter(l -> action == null || l.getAction() == action)
                    .toList();
            return new PagedResult<>(filtered, page, size, filtered.size(), 1);
        }
    }

    static class RecordingOutboxPort implements AuthOutboxPersistencePort {
        final List<String> events = new ArrayList<>();

        @Override
        public void saveEvent(String aggregateType, UUID aggregateId, String eventType, Map<String, Object> payload) {
            events.add(eventType + ":" + aggregateId);
        }
    }

    static class StubCompanyOwnershipPort implements CompanyOwnershipPort {
        final Map<UUID, List<UUID>> ownedCompanies = new HashMap<>();
        final Map<UUID, List<OwnedCompanySummary>> ownedSummaries = new HashMap<>();
        boolean failWithUpstreamUnavailable;
        int lookupCount;

        @Override
        public List<UUID> getOwnedCompanyIds(UUID userId) {
            lookupCount++;
            if (failWithUpstreamUnavailable) {
                throw new AuthException("UPSTREAM_UNAVAILABLE", "Timeout", AuthDomainStatus.SERVICE_UNAVAILABLE);
            }
            if (ownedSummaries.containsKey(userId)) {
                return ownedSummaries.get(userId).stream().map(OwnedCompanySummary::id).toList();
            }
            return ownedCompanies.getOrDefault(userId, List.of());
        }

        @Override
        public List<OwnedCompanySummary> getOwnedCompanies(UUID userId) {
            lookupCount++;
            if (failWithUpstreamUnavailable) {
                throw new AuthException("UPSTREAM_UNAVAILABLE", "Timeout", AuthDomainStatus.SERVICE_UNAVAILABLE);
            }
            if (ownedSummaries.containsKey(userId)) {
                return ownedSummaries.get(userId);
            }
            return ownedCompanies.getOrDefault(userId, List.of()).stream()
                    .map(id -> new OwnedCompanySummary(id, "Demo Company", "ACTIVE", "VERIFIED"))
                    .toList();
        }
    }
}
