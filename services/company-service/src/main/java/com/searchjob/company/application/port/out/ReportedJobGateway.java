package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.ReportJobAction;
import java.time.Instant;
import java.util.UUID;

public interface ReportedJobGateway {
    record Snapshot(UUID jobId, String title, String content) {}
    record Receipt(UUID id, UUID jobPostId, UUID reportId, UUID actorId,
                   ReportJobAction action, String reason, Instant createdAt, String jobSnapshot) {}
    Snapshot snapshot(UUID jobId);
    Receipt moderate(UUID jobId, UUID reportId, UUID actorId, ReportJobAction action, String reason);
}
