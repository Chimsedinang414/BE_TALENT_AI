package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.application.port.in.OwnedCompanySummary;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Detailed user representation for admin inspection (excludes passwordHash and tokens). */
public record AdminUserDetailResponse(
        UUID id,
        String email,
        String displayName,
        String avatarUrl,
        String phone,
        String address,
        UserStatus status,
        boolean emailVerified,
        Set<String> roles,
        Instant lockedAt,
        String lockedReason,
        UUID lockedBy,
        Instant createdAt,
        Instant updatedAt,
        List<OwnedCompanySummary> ownedCompanies
) {
    public static AdminUserDetailResponse from(User user) {
        return from(user, List.of());
    }

    public static AdminUserDetailResponse from(User user, List<OwnedCompanySummary> ownedCompanies) {
        return new AdminUserDetailResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                user.getPhone(),
                user.getAddress(),
                user.getStatus(),
                user.isEmailVerified(),
                user.extractRoleNames(),
                user.getLockedAt(),
                user.getLockedReason(),
                user.getLockedBy(),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                ownedCompanies != null ? List.copyOf(ownedCompanies) : List.of()
        );
    }
}
