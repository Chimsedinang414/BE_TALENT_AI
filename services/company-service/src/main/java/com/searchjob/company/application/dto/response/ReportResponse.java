package com.searchjob.company.application.dto.response;

import com.searchjob.company.domain.model.ReportReason;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import java.time.Instant;
import java.util.UUID;

public record ReportResponse(

        UUID id,

        UUID reporterUserId,

        ReportTargetType targetType,

        String targetId,

        String targetTitle,

        ReportReason reason,

        String description,

        String evidenceUrl,

        ReportStatus status,

        String adminNote,

        UUID resolvedBy,

        Instant resolvedAt,

        Instant createdAt,

        Instant updatedAt,
        com.searchjob.company.domain.model.ReportJobAction action,
        String actionReason,
        UUID actionBy,
        UUID moderationLogId,
        Instant actionAt,
        String jobSnapshot,
        String moderatedJobSnapshot
) {}
