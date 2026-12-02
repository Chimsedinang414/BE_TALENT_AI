package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.service.ReportJobService;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Clock;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ManagedReportJobService extends ReportJobService {
    public ManagedReportJobService(AdminJobCommandStore jobs, JobModerationLogStore logs,
                                   JobEvidenceEncoder evidence, Clock clock) {
        super(jobs, logs, evidence, clock);
    }

    @Override
    @Transactional(readOnly = true)
    public Snapshot snapshot(UUID jobId) {
        return super.snapshot(jobId);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobModerationLog moderate(UUID jobId, UUID reportId, UUID actorId,
                                     JobModerationAction action, String reason) {
        return super.moderate(jobId, reportId, actorId, action, reason);
    }
}
