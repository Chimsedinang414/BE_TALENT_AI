package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;

import java.time.Instant;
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
        Instant updatedAt
) {
    public static AdminUserDetailResponse from(User user) {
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
                user.getUpdatedAt()
        );
    }
}
