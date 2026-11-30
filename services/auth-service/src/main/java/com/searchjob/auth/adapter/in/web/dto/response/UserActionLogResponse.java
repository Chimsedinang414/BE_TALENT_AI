package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Response item for a single user moderation history entry. */
public record UserActionLogResponse(
        UUID id,
        UserActionType action,
        UUID actorId,
        String actorEmail,
        String actorDisplayName,
        String reason,
        Map<String, Object> oldValue,
        Map<String, Object> newValue,
        Instant createdAt
) {
    public static UserActionLogResponse from(UserActionLog log) {
        return new UserActionLogResponse(
                log.getId(),
                log.getAction(),
                log.getActorId(),
                log.getActorEmail(),
                log.getActorDisplayName(),
                log.getReason(),
                log.getOldValue(),
                log.getNewValue(),
                log.getCreatedAt()
        );
    }
}
