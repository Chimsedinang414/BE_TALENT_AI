package com.searchjob.jobpostingservice.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Domain record of an administrative moderation action on a job posting. */
public record JobModerationLog(
        UUID id,
        UUID jobPostId,
        UUID actorId,
        JobModerationAction action,
        String reason,
        PostStatus oldStatus,
        PostStatus newStatus,
        Instant createdAt
) {
    public static JobModerationLog create(
            UUID jobPostId,
            UUID actorId,
            JobModerationAction action,
            String reason,
            PostStatus oldStatus,
            PostStatus newStatus,
            Instant now) {
        return new JobModerationLog(
                UUID.randomUUID(),
                jobPostId,
                actorId,
                action,
                reason,
                oldStatus,
                newStatus,
                now
        );
    }
}
