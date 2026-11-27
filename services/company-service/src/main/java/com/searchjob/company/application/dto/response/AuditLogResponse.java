package com.searchjob.company.application.dto.response;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        UUID actorId,
        String actorRole,
        String action,
        String resourceType,
        String resourceId,
        String description,
        String oldValue,
        String newValue,
        String ipAddress,
        String userAgent,
        Instant createdAt
) {}
