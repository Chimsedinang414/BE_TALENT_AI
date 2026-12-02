package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.usecase.ReportJobUseCase;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/** A report ID is the idempotency key. The job lock serializes mutations and receipt creation. */
public class ReportJobService implements ReportJobUseCase {
    private final AdminJobCommandStore jobs;
    private final JobModerationLogStore logs;
    private final JobEvidenceEncoder evidence;
    private final Clock clock;

    public ReportJobService(AdminJobCommandStore jobs, JobModerationLogStore logs,
                            JobEvidenceEncoder evidence, Clock clock) {
        this.jobs = jobs;
        this.logs = logs;
        this.evidence = evidence;
        this.clock = clock;
    }

    @Override
    public Snapshot snapshot(UUID jobId) {
        var job = jobs.findById(jobId).orElseThrow(JobPostService::notFound);
        // Reports can only be submitted against published content still visible to users.
        if (job.isDeleted() || com.searchjob.jobpostingservice.domain.policy.JobEligibilityPolicy.effectiveStatus(
                job, clock.instant()) != PostStatus.ACTIVE) throw JobPostService.notFound();
        return new Snapshot(jobId, job.getTitle(), evidence.encode(job, clock.instant()));
    }

    @Override
    public JobModerationLog moderate(UUID jobId, UUID reportId, UUID actorId,
                                     JobModerationAction action, String reason) {
        if (reportId == null || actorId == null ||
                (action != JobModerationAction.HIDE && action != JobModerationAction.SOFT_DELETE)) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Report, actor and HIDE/SOFT_DELETE action are required");
        }
        if (reason == null || reason.strip().length() < 5 || reason.strip().length() > 500) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Reason must be between 5 and 500 characters", "reason");
        }
        reason = reason.strip();
        var job = jobs.findByIdForUpdate(jobId).orElseThrow(JobPostService::notFound);
        var previous = logs.findByReportId(reportId);
        if (previous.isPresent()) {
            var receipt = previous.get();
            if (!jobId.equals(receipt.jobPostId()) || action != receipt.action() || !Objects.equals(reason, receipt.reason())) {
                throw new JobException(CONFLICT, "REPORT_ACTION_CONFLICT", "This report already has a different moderation decision");
            }
            return receipt;
        }
        var now = clock.instant();
        var before = job.getStatus();
        String snapshot = evidence.encode(job, now);
        // Already hidden/deleted by another case is a successful enforcement, with its own receipt.
        if (action == JobModerationAction.HIDE && !job.isDeleted() && before != PostStatus.HIDDEN) {
            job.setStatus(PostStatus.HIDDEN);
            job.setHiddenAt(now);
            job.setHiddenBy(actorId);
            job.setHiddenReason(reason);
            job.setUpdatedAt(now);
            jobs.saveAndFlush(job);
        } else if (action == JobModerationAction.SOFT_DELETE && !job.isDeleted()) {
            job.setDeleted(true);
            job.setDeletedAt(now);
            job.setDeletedBy(actorId);
            job.setDeleteReason(reason);
            job.setUpdatedAt(now);
            jobs.saveAndFlush(job);
        }
        return logs.save(new JobModerationLog(UUID.randomUUID(), jobId, actorId, action,
                reason, before, job.getStatus(), now, reportId, snapshot));
    }
}
