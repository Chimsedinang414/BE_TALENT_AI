package com.searchjob.auth.domain.model;

import com.searchjob.auth.domain.exception.AccountDisabledException;
import com.searchjob.auth.domain.service.EmailNormalizer;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Pure domain aggregate representing an authenticated platform account. */
public class User {

    private UUID id;
    private String email;
    private String passwordHash;
    private String displayName;
    private String avatarUrl;
    private String phone;
    private String address;
    private UserStatus status = UserStatus.ACTIVE;
    private boolean emailVerified;
    private Set<Role> roles = new HashSet<>();
    private Instant lockedAt;
    private String lockedReason;
    private UUID lockedBy;
    private Instant tokensValidAfter;
    private long version;
    private Instant createdAt;
    private Instant updatedAt;

    public User() {
    }

    public User(UUID id, String email, String passwordHash, String displayName, String avatarUrl,
                String phone, String address, UserStatus status, boolean emailVerified,
                Set<Role> roles, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.phone = phone;
        this.address = address;
        this.status = status != null ? status : UserStatus.ACTIVE;
        this.emailVerified = emailVerified;
        this.roles = roles != null ? new HashSet<>(roles) : new HashSet<>();
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static User registerLocal(String rawEmail, String passwordHash, String displayName, Role initialRole) {
        return new User(
                null,
                EmailNormalizer.canonicalize(rawEmail),
                passwordHash,
                displayName.trim(),
                null,
                null,
                null,
                UserStatus.ACTIVE,
                false,
                new HashSet<>(Collections.singletonList(initialRole)),
                null,
                null
        );
    }

    public static User registerSocial(String email, String displayName, String avatarUrl, Role initialRole) {
        String canonicalEmail = EmailNormalizer.canonicalize(email);
        return new User(
                null,
                canonicalEmail != null ? canonicalEmail : email,
                null,
                displayName != null ? displayName : "Social User",
                avatarUrl,
                null,
                null,
                UserStatus.ACTIVE,
                true,
                new HashSet<>(Collections.singletonList(initialRole)),
                null,
                null
        );
    }

    public static RoleName sanitizeSelfAssignedRole(RoleName requestedRole) {
        if (requestedRole == null || requestedRole == RoleName.ADMIN) {
            return RoleName.CANDIDATE;
        }
        return requestedRole;
    }

    public void assertActive(String disabledMessage) {
        if (status != UserStatus.ACTIVE) {
            throw new AccountDisabledException(disabledMessage);
        }
    }

    public void updateProfile(String fullName, String rawPhone, String rawAddress) {
        if (fullName != null) {
            this.displayName = fullName.strip();
        }
        if (rawPhone != null) {
            String stripped = rawPhone.strip();
            this.phone = stripped.isEmpty() ? null : stripped;
        }
        if (rawAddress != null) {
            String stripped = rawAddress.strip();
            this.address = stripped.isEmpty() ? null : stripped;
        }
    }

    public void linkSocialDefaults(String socialAvatarUrl) {
        if (!this.emailVerified) {
            this.emailVerified = true;
        }
        updateAvatarIfAbsent(socialAvatarUrl);
    }

    public boolean updateAvatarIfAbsent(String socialAvatarUrl) {
        if (this.avatarUrl == null && socialAvatarUrl != null) {
            this.avatarUrl = socialAvatarUrl;
            return true;
        }
        return false;
    }

    public void updateAvatarUrl(String rawAvatarUrl) {
        if (rawAvatarUrl == null) {
            this.avatarUrl = null;
            return;
        }
        String stripped = rawAvatarUrl.strip();
        this.avatarUrl = stripped.isEmpty() ? null : stripped;
    }

    public Set<String> extractRoleNames() {
        return roles.stream()
                .map(Role::getName)
                .map(Enum::name)
                .collect(Collectors.toSet());
    }

    public Set<String> extractPermissionStrings() {
        Set<String> permissions = new HashSet<>();
        for (Role role : roles) {
            for (Permission permission : role.getPermissions()) {
                permissions.add(permission.getPermissionString());
            }
        }
        return permissions;
    }

    public boolean hasPermission(String resource, String action) {
        return roles.stream()
                .flatMap(role -> role.getPermissions().stream())
                .anyMatch(permission -> permission.matches(resource, action));
    }

    public boolean isLocked() {
        return status == UserStatus.DISABLED && lockedAt != null;
    }

    public boolean hasRole(RoleName roleName) {
        return roles.stream().anyMatch(role -> role.getName() == roleName);
    }

    public void lock(UUID adminId, String reason, Instant now) {
        this.status = UserStatus.DISABLED;
        this.lockedAt = now;
        this.lockedReason = reason;
        this.lockedBy = adminId;
        this.tokensValidAfter = now;
    }

    public void unlock() {
        this.status = UserStatus.ACTIVE;
        this.lockedAt = null;
        this.lockedReason = null;
        this.lockedBy = null;
    }

    public void markDeleted(Instant now) {
        this.status = UserStatus.DELETED;
        this.lockedAt = null;
        this.lockedReason = null;
        this.lockedBy = null;
        this.tokensValidAfter = now;
    }

    public void updateRoles(Set<Role> newRoles, Instant now) {
        this.roles = newRoles != null ? new HashSet<>(newRoles) : new HashSet<>();
        this.tokensValidAfter = now;
    }

    public boolean isTokenRevoked(Instant issuedAt) {
        return tokensValidAfter != null
                && issuedAt != null
                && issuedAt.getEpochSecond() <= tokensValidAfter.getEpochSecond();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public UserStatus getStatus() { return status; }
    public void setStatus(UserStatus status) { this.status = status != null ? status : UserStatus.ACTIVE; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public Set<Role> getRoles() { return roles; }
    public void setRoles(Set<Role> roles) { this.roles = roles != null ? roles : new HashSet<>(); }
    public Instant getLockedAt() { return lockedAt; }
    public void setLockedAt(Instant lockedAt) { this.lockedAt = lockedAt; }
    public String getLockedReason() { return lockedReason; }
    public void setLockedReason(String lockedReason) { this.lockedReason = lockedReason; }
    public UUID getLockedBy() { return lockedBy; }
    public void setLockedBy(UUID lockedBy) { this.lockedBy = lockedBy; }
    public Instant getTokensValidAfter() { return tokensValidAfter; }
    public void setTokensValidAfter(Instant tokensValidAfter) { this.tokensValidAfter = tokensValidAfter; }
    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
