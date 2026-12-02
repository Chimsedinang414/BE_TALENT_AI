package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.domain.model.JobModerationAction;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import java.util.UUID;

public interface ReportJobUseCase {
    record Snapshot(UUID jobId, String title, String content) {}
    Snapshot snapshot(UUID jobId);
    JobModerationLog moderate(UUID jobId, UUID reportId, UUID actorId, JobModerationAction action, String reason);
}
