package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.AdminUserDetailResult;
import com.searchjob.auth.application.port.in.AdminUserSearchQuery;
import com.searchjob.auth.application.port.in.AdminUserUseCases;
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
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;
import com.searchjob.auth.domain.model.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pure Java application service implementing administrative user management use cases. */
public class AdminUserApplicationService implements AdminUserUseCases {

    private static final Logger log = LoggerFactory.getLogger(AdminUserApplicationService.class);
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "email", "displayName", "status");
    private static final int MIN_QUERY_LENGTH = 2;
    private static final int MAX_QUERY_LENGTH = 100;
    private static final int MAX_PAGE_SIZE = 100;
    private static final long REVOCATION_TTL_BUFFER_SECONDS = 60L;

    private final UserPersistencePort userPort;
    private final RolePersistencePort rolePort;
    private final RefreshTokenPersistencePort refreshTokenPort;
    private final TokenRevocationPort tokenRevocationPort;
    private final TokenProviderPort tokenProviderPort;
    private final UserActionLogPersistencePort actionLogPort;
    private final AuthOutboxPersistencePort outboxPort;
    private final CompanyOwnershipPort companyOwnershipPort;
    private final RoleChangeContextPolicy roleChangeContextPolicy;
    private final TransactionPort transactionPort;
    private final Clock clock;

    public AdminUserApplicationService(
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            TokenRevocationPort tokenRevocationPort,
            TokenProviderPort tokenProviderPort,
            UserActionLogPersistencePort actionLogPort,
            AuthOutboxPersistencePort outboxPort,
            CompanyOwnershipPort companyOwnershipPort,
            TransactionPort transactionPort,
            Clock clock) {
        this.userPort = userPort;
        this.rolePort = rolePort;
        this.refreshTokenPort = refreshTokenPort;
        this.tokenRevocationPort = tokenRevocationPort;
        this.tokenProviderPort = tokenProviderPort;
        this.actionLogPort = actionLogPort;
        this.outboxPort = outboxPort;
        this.companyOwnershipPort = companyOwnershipPort;
        this.roleChangeContextPolicy = new RoleChangeContextPolicy(companyOwnershipPort);
        this.transactionPort = transactionPort;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    public PagedResult<User> listUsers(AdminUserSearchQuery query) {
        String normalizedQ = normalizeSearchQuery(query.q());
        int page = Math.max(query.page(), 0);
        int size = normalizePageSize(query.size());
        SortSpec sort = parseSort(query.sort());

        return userPort.searchUsers(
                normalizedQ,
                query.role(),
                query.status(),
                query.locked(),
                page,
                size,
                sort.field(),
                sort.ascending()
        );
    }

    @Override
    public User getUserDetail(UUID adminId, UUID targetUserId) {
        User user = userPort.findById(targetUserId)
                .orElseThrow(() -> userNotFound(targetUserId));
        log.info("{\"event\":\"ADMIN_VIEW_USER\",\"actorId\":\"{}\",\"targetId\":\"{}\"}", adminId, targetUserId);
        return user;
    }

    @Override
    public AdminUserDetailResult getUserDetailWithCompanies(UUID adminId, UUID targetUserId) {
        User user = getUserDetail(adminId, targetUserId);
        List<OwnedCompanySummary> ownedCompanies = user.hasRole(RoleName.RECRUITER)
                ? fetchOwnedCompanySummariesBestEffort(targetUserId)
                : List.of();
        return new AdminUserDetailResult(user, ownedCompanies);
    }

    @Override
    public LockUserResult lockUser(UUID adminId, UUID targetUserId, String reason) {
        String normalizedReason = normalizeReason(reason);
        Instant now = clock.instant();

        User lockedUser = TransactionSupport.inTransaction(transactionPort, () -> {
            User actor = requireActiveAdmin(adminId);
            User target = findUserForUpdate(targetUserId);

            if (targetUserId.equals(adminId)) {
                throw new AuthException("SELF_ACTION_FORBIDDEN", "Admin cannot lock their own account", AuthDomainStatus.BAD_REQUEST);
            }
            if (target.getStatus() == UserStatus.DELETED) {
                throw accountAlreadyDeleted();
            }
            if (target.hasRole(RoleName.ADMIN)) {
                throw new AuthException("ADMIN_LOCK_FORBIDDEN", "Cannot lock an ADMIN account; demote role first", AuthDomainStatus.FORBIDDEN);
            }
            if (target.getStatus() == UserStatus.DISABLED) {
                if (target.isLocked()) {
                    throw new AuthException("ALREADY_LOCKED", "Account is already locked", AuthDomainStatus.CONFLICT);
                }
                throw new AuthException("ACCOUNT_ALREADY_DISABLED", "Account is already disabled", AuthDomainStatus.CONFLICT);
            }

            target.lock(adminId, normalizedReason, now);
            User saved = userPort.save(target);
            refreshTokenPort.revokeAllByUserId(targetUserId);
            publishRevocation(targetUserId, now);

            actionLogPort.save(UserActionLog.create(
                    targetUserId,
                    actor,
                    UserActionType.LOCK,
                    normalizedReason,
                    Map.of("status", UserStatus.ACTIVE.name()),
                    Map.of("status", UserStatus.DISABLED.name()),
                    now
            ));

            outboxPort.saveEvent(
                    "USER",
                    targetUserId,
                    "UserLocked",
                    Map.of(
                            "userId", targetUserId.toString(),
                            "actorId", adminId.toString(),
                            "reason", normalizedReason,
                            "lockedAt", now.toString()
                    )
            );
            return saved;
        });

        List<OwnedCompanySummary> ownedCompanies = fetchOwnedCompanySummariesBestEffort(targetUserId);
        List<UUID> ownedCompanyIds = ownedCompanies.stream().map(OwnedCompanySummary::id).toList();
        return new LockUserResult(lockedUser, ownedCompanyIds, ownedCompanies);
    }

    @Override
    public User unlockUser(UUID adminId, UUID targetUserId, String reason) {
        String normalizedReason = normalizeReason(reason);
        Instant now = clock.instant();

        return TransactionSupport.inTransaction(transactionPort, () -> {
            User actor = requireActiveAdmin(adminId);
            User target = findUserForUpdate(targetUserId);

            if (target.getStatus() != UserStatus.DISABLED || !target.isLocked()) {
                throw new AuthException("ACCOUNT_NOT_LOCKED", "Account is not locked by an administrator", AuthDomainStatus.CONFLICT);
            }

            target.unlock();
            User saved = userPort.save(target);

            actionLogPort.save(UserActionLog.create(
                    targetUserId,
                    actor,
                    UserActionType.UNLOCK,
                    normalizedReason,
                    Map.of("status", UserStatus.DISABLED.name()),
                    Map.of("status", UserStatus.ACTIVE.name()),
                    now
            ));

            outboxPort.saveEvent(
                    "USER",
                    targetUserId,
                    "UserUnlocked",
                    Map.of(
                            "userId", targetUserId.toString(),
                            "actorId", adminId.toString(),
                            "reason", normalizedReason,
                            "unlockedAt", now.toString()
                    )
            );
            return saved;
        });
    }

    @Override
    public void deleteUser(UUID adminId, UUID targetUserId, String reason) {
        String normalizedReason = normalizeReason(reason);
        Instant now = clock.instant();

        TransactionSupport.runInTransaction(transactionPort, () -> {
            User actor = requireActiveAdmin(adminId);
            User target = findUserForUpdate(targetUserId);

            if (targetUserId.equals(adminId)) {
                throw new AuthException("SELF_ACTION_FORBIDDEN", "Admin cannot delete their own account", AuthDomainStatus.BAD_REQUEST);
            }
            if (target.getStatus() == UserStatus.DELETED) {
                throw accountAlreadyDeleted();
            }
            if (target.hasRole(RoleName.ADMIN)) {
                userPort.acquireAdminSetAdvisoryLock();
                if (target.getStatus() == UserStatus.ACTIVE
                        && userPort.countActiveAdminsExcluding(targetUserId) == 0) {
                    throw new AuthException("LAST_ADMIN_FORBIDDEN", "Cannot delete the last active ADMIN", AuthDomainStatus.CONFLICT);
                }
            }

            UserStatus previousStatus = target.getStatus();
            target.markDeleted(now);
            userPort.save(target);
            refreshTokenPort.revokeAllByUserId(targetUserId);
            publishRevocation(targetUserId, now);

            actionLogPort.save(UserActionLog.create(
                    targetUserId,
                    actor,
                    UserActionType.ACCOUNT_DELETE,
                    normalizedReason,
                    Map.of("status", previousStatus.name()),
                    Map.of("status", UserStatus.DELETED.name()),
                    now
            ));

            outboxPort.saveEvent(
                    "USER",
                    targetUserId,
                    "UserDeleted",
                    Map.of(
                            "userId", targetUserId.toString(),
                            "actorId", adminId.toString(),
                            "reason", normalizedReason,
                            "deletedAt", now.toString()
                    )
            );
        });
    }

    @Override
    public User updateUserRoles(UUID adminId, UUID targetUserId, Set<RoleName> requestedRoles, String reason) {
        if (requestedRoles == null || requestedRoles.isEmpty()) {
            throw new AuthException("VALIDATION_FAILED", "At least one role must be specified", AuthDomainStatus.BAD_REQUEST);
        }
        String normalizedReason = normalizeReason(reason);
        Instant now = clock.instant();

        User updatedUser = TransactionSupport.inTransaction(transactionPort, () -> {
            User target = findUserForUpdate(targetUserId);
            if (target.getStatus() == UserStatus.DELETED) {
                throw accountAlreadyDeleted();
            }
            Set<RoleName> currentRoleNames = target.getRoles().stream()
                    .map(Role::getName)
                    .collect(java.util.stream.Collectors.toSet());

            boolean touchesAdmin = currentRoleNames.contains(RoleName.ADMIN) || requestedRoles.contains(RoleName.ADMIN);
            if (touchesAdmin) {
                userPort.acquireAdminSetAdvisoryLock();
            }

            User actor = requireActiveAdmin(adminId);

            if (currentRoleNames.equals(requestedRoles)) {
                throw new AuthException("ROLES_UNCHANGED", "User already has the specified roles", AuthDomainStatus.CONFLICT);
            }
            if (targetUserId.equals(adminId) && !requestedRoles.contains(RoleName.ADMIN)) {
                throw new AuthException("SELF_DEMOTE_FORBIDDEN", "Admin cannot remove ADMIN role from their own account", AuthDomainStatus.BAD_REQUEST);
            }
            if (currentRoleNames.contains(RoleName.ADMIN) && !requestedRoles.contains(RoleName.ADMIN)) {
                long remainingAdmins = userPort.countActiveAdminsExcluding(targetUserId);
                if (remainingAdmins == 0) {
                    throw new AuthException("LAST_ADMIN_FORBIDDEN", "Cannot demote the last active ADMIN", AuthDomainStatus.CONFLICT);
                }
            }
            if (currentRoleNames.contains(RoleName.RECRUITER) && !requestedRoles.contains(RoleName.RECRUITER)) {
                roleChangeContextPolicy.assertRecruiterRoleCanBeRemoved(targetUserId);
            }

            Set<Role> resolvedRoles = resolveRoles(requestedRoles);
            List<String> oldRolesList = currentRoleNames.stream().map(Enum::name).sorted().toList();
            List<String> newRolesList = requestedRoles.stream().map(Enum::name).sorted().toList();

            target.updateRoles(resolvedRoles, now);
            User saved = userPort.save(target);
            refreshTokenPort.revokeAllByUserId(targetUserId);
            publishRevocation(targetUserId, now);

            actionLogPort.save(UserActionLog.create(
                    targetUserId,
                    actor,
                    UserActionType.ROLE_UPDATE,
                    normalizedReason,
                    Map.of("roles", oldRolesList),
                    Map.of("roles", newRolesList),
                    now
            ));

            outboxPort.saveEvent(
                    "USER",
                    targetUserId,
                    "UserRolesChanged",
                    Map.of(
                            "userId", targetUserId.toString(),
                            "actorId", adminId.toString(),
                            "oldRoles", oldRolesList,
                            "newRoles", newRolesList,
                            "reason", normalizedReason,
                            "changedAt", now.toString()
                    )
            );
            return saved;
        });

        return updatedUser;
    }

    @Override
    public PagedResult<UserActionLog> getUserHistory(UUID targetUserId, UserActionType action, int page, int size) {
        userPort.findById(targetUserId).orElseThrow(() -> userNotFound(targetUserId));
        return actionLogPort.findByUserId(targetUserId, action, Math.max(page, 0), normalizePageSize(size));
    }

    private User requireActiveAdmin(UUID adminId) {
        User actor = userPort.findById(adminId)
                .orElseThrow(() -> new AuthException("FORBIDDEN", "Admin account not found", AuthDomainStatus.FORBIDDEN));
        if (actor.getStatus() != UserStatus.ACTIVE || !actor.hasRole(RoleName.ADMIN)) {
            throw new AuthException("FORBIDDEN", "Active ADMIN privileges are required", AuthDomainStatus.FORBIDDEN);
        }
        return actor;
    }

    private User findUserForUpdate(UUID userId) {
        return userPort.findByIdForUpdate(userId)
                .orElseThrow(() -> userNotFound(userId));
    }

    private Set<Role> resolveRoles(Set<RoleName> roleNames) {
        Set<Role> resolved = new HashSet<>();
        for (RoleName roleName : roleNames) {
            Role role = rolePort.findByName(roleName)
                    .orElseThrow(() -> new AuthException("ROLE_NOT_FOUND", "Role not found: " + roleName, AuthDomainStatus.BAD_REQUEST));
            resolved.add(role);
        }
        return resolved;
    }

    private void publishRevocation(UUID userId, Instant validAfter) {
        long ttl = tokenProviderPort.getAccessTokenExpirationSeconds() + REVOCATION_TTL_BUFFER_SECONDS;
        tokenRevocationPort.revokeUserTokensAfter(userId, validAfter, ttl);
    }

    private List<OwnedCompanySummary> fetchOwnedCompanySummariesBestEffort(UUID userId) {
        if (companyOwnershipPort == null) {
            return List.of();
        }
        try {
            return companyOwnershipPort.getOwnedCompanies(userId);
        } catch (Exception ex) {
            log.warn("[AdminUser] Best-effort company ownership lookup failed for userId={}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    private static AuthException userNotFound(UUID userId) {
        return new AuthException("USER_NOT_FOUND", "User not found with id: " + userId, AuthDomainStatus.NOT_FOUND);
    }

    private static AuthException accountAlreadyDeleted() {
        return new AuthException("ACCOUNT_ALREADY_DELETED", "Account has already been deleted", AuthDomainStatus.CONFLICT);
    }

    private static String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new AuthException("VALIDATION_FAILED", "Reason is required", AuthDomainStatus.BAD_REQUEST);
        }
        String trimmed = reason.strip();
        if (trimmed.length() < 5 || trimmed.length() > 500) {
            throw new AuthException("VALIDATION_FAILED", "Reason must be between 5 and 500 characters", AuthDomainStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private static String normalizeSearchQuery(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String trimmed = q.strip();
        if (trimmed.length() < MIN_QUERY_LENGTH || trimmed.length() > MAX_QUERY_LENGTH) {
            throw new AuthException("VALIDATION_FAILED", "Search query must be between 2 and 100 characters", AuthDomainStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private static int normalizePageSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private static SortSpec parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return new SortSpec("createdAt", false);
        }
        String[] parts = sort.split(",");
        String field = parts[0].strip();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new AuthException("INVALID_SORT", "Unsupported sort field: " + field, AuthDomainStatus.BAD_REQUEST);
        }
        boolean ascending = false;
        if (parts.length > 1) {
            String dir = parts[1].strip().toLowerCase();
            if ("asc".equals(dir)) {
                ascending = true;
            } else if (!"desc".equals(dir)) {
                throw new AuthException("INVALID_SORT", "Unsupported sort direction: " + dir, AuthDomainStatus.BAD_REQUEST);
            }
        }
        return new SortSpec(field, ascending);
    }

    private record SortSpec(String field, boolean ascending) {}
}
