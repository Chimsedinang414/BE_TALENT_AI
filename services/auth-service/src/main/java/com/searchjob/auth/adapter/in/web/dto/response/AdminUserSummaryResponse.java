package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Summary user representation returned by admin user list endpoint. */
public record AdminUserSummaryResponse(
        UUID id,
        String email,
        String displayName,
        String avatarUrl,
        UserStatus status,
        boolean emailVerified,
        Set<String> roles,
        Instant lockedAt,
        String lockedReason,
        Instant createdAt
) {
    public static AdminUserSummaryResponse from(User user) {
        return new AdminUserSummaryResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                user.getStatus(),
                user.isEmailVerified(),
                user.extractRoleNames(),
                user.getLockedAt(),
                user.getLockedReason(),
                user.getCreatedAt()
        );
    }
}
