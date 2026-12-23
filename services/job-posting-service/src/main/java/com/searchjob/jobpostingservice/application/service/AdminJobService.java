package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.AdminJobCommandStore;
import com.searchjob.jobpostingservice.application.port.JobPostingQuotaPort;
import com.searchjob.jobpostingservice.application.port.JobModerationLogStore;
import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.usecase.AdminJobUseCase;
import com.searchjob.jobpostingservice.domain.model.JobModerationAction;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public class AdminJobService implements AdminJobUseCase {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt", "updatedAt", "publishedAt", "deadline", "title");
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminJobCommandStore jobs;
    private final JobModerationLogStore moderationLogs;
    private final JobPostingQuotaPort postingQuota;
    private final Clock clock;

    public AdminJobService(
            AdminJobCommandStore jobs,
            JobModerationLogStore moderationLogs,
            JobPostingQuotaPort postingQuota,
            Clock clock) {
        this.jobs = jobs;
        this.moderationLogs = moderationLogs;
        this.postingQuota = postingQuota;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    public PageResponse<AdminJobDetailResponse> listJobs(
            String q,
            UUID companyId,
            PostStatus status,
            boolean includeDeleted,
            int page,
            int size,
            String sort) {
        String normalizedQ = normalizeSearchQuery(q);
        int normalizedPage = Math.max(page, 0);
        int normalizedSize = normalizePageSize(size);
        SortSpec sortSpec = parseSort(sort);
        Instant now = clock.instant();

        return jobs.searchAdmin(
                normalizedQ,
                companyId,
                status,
                includeDeleted,
                normalizedPage,
                normalizedSize,
                sortSpec.field(),
                sortSpec.ascending())
                .map(job -> AdminJobDetailResponse.from(job, now));
    }

    @Override
    public AdminJobDetailResponse getJobDetail(UUID jobId) {
        JobPost job = jobs.findById(jobId).orElseThrow(JobPostService::notFound);
        return AdminJobDetailResponse.from(job, clock.instant());
    }

    @Override
    public AdminJobDetailResponse approveJob(UUID jobId, UUID adminId, String note) {
        Instant now = clock.instant();
        JobPost job = findForModeration(jobId);
        if (job.getStatus() != PostStatus.PENDING_REVIEW) {
            throw invalidTransition("Only PENDING_REVIEW jobs can be approved");
        }
        String normalizedNote = normalizeOptionalNote(note, "Approved by administrator");
        PostStatus oldStatus = job.getStatus();

        if (job.getPublishedAt() == null) {
            if (job.getCreatedBy() == null) {
                throw new JobException(
                        FORBIDDEN,
                        "SUBSCRIPTION_ACCOUNT_REQUIRED",
                        "A recruiter account is required to consume posting quota");
            }
            postingQuota.consumePost(job.getCreatedBy(), jobId);
        }
        job.setStatus(PostStatus.ACTIVE);
        if (job.getPublishedAt() == null) {
            job.setPublishedAt(now);
        }
        job.setReviewedBy(adminId);
        job.setReviewedAt(now);
        job.setModerationNote(normalizedNote);
        job.setUpdatedAt(now);

        JobPost saved = jobs.saveAndFlush(job);
        moderationLogs.save(JobModerationLog.create(
                jobId, adminId, JobModerationAction.APPROVE, normalizedNote, oldStatus, PostStatus.ACTIVE, now));
        return AdminJobDetailResponse.from(saved, now);
    }

    @Override
    public AdminJobDetailResponse rejectJob(UUID jobId, UUID adminId, String reason) {
        String normalizedReason = normalizeRequiredReason(reason);
        Instant now = clock.instant();
        JobPost job = findForModeration(jobId);
        if (job.getStatus() != PostStatus.PENDING_REVIEW) {
            throw invalidTransition("Only PENDING_REVIEW jobs can be rejected");
        }
        PostStatus oldStatus = job.getStatus();

        job.setStatus(PostStatus.REJECTED);
        job.setReviewedBy(adminId);
        job.setReviewedAt(now);
        job.setModerationNote(normalizedReason);
        job.setUpdatedAt(now);

        JobPost saved = jobs.saveAndFlush(job);
        moderationLogs.save(JobModerationLog.create(
                jobId, adminId, JobModerationAction.REJECT, normalizedReason, oldStatus, PostStatus.REJECTED, now));
        return AdminJobDetailResponse.from(saved, now);
    }

    @Override
    public AdminJobDetailResponse hideJob(UUID jobId, UUID adminId, String reason) {
        String normalizedReason = normalizeRequiredReason(reason);
        Instant now = clock.instant();
        JobPost job = findForModeration(jobId);
        if (job.getStatus() == PostStatus.HIDDEN) {
            throw new JobException(CONFLICT, "JOB_ALREADY_HIDDEN", "Job is already hidden");
        }
        PostStatus oldStatus = job.getStatus();

        job.setStatus(PostStatus.HIDDEN);
        job.setHiddenAt(now);
        job.setHiddenBy(adminId);
        job.setHiddenReason(normalizedReason);
        job.setUpdatedAt(now);

        JobPost saved = jobs.saveAndFlush(job);
        moderationLogs.save(JobModerationLog.create(
                jobId, adminId, JobModerationAction.HIDE, normalizedReason, oldStatus, PostStatus.HIDDEN, now));
        return AdminJobDetailResponse.from(saved, now);
    }

    @Override
    public AdminJobDetailResponse unhideJob(UUID jobId, UUID adminId, String reason) {
        String normalizedReason = normalizeRequiredReason(reason);
        Instant now = clock.instant();
        JobPost job = findForModeration(jobId);
        if (job.getStatus() != PostStatus.HIDDEN) {
            throw new JobException(CONFLICT, "JOB_NOT_HIDDEN", "Job is not hidden");
        }
        PostStatus oldStatus = job.getStatus();

        job.setStatus(PostStatus.PAUSED);
        job.setHiddenAt(null);
        job.setHiddenBy(null);
        job.setHiddenReason(null);
        job.setUpdatedAt(now);

        JobPost saved = jobs.saveAndFlush(job);
        moderationLogs.save(JobModerationLog.create(
                jobId, adminId, JobModerationAction.UNHIDE, normalizedReason, oldStatus, PostStatus.PAUSED, now));
        return AdminJobDetailResponse.from(saved, now);
    }

    @Override
    public AdminJobDetailResponse softDeleteJob(UUID jobId, UUID adminId, String reason) {
        String normalizedReason = normalizeRequiredReason(reason);
        Instant now = clock.instant();
        JobPost job = jobs.findByIdForUpdate(jobId).orElseThrow(JobPostService::notFound);
        if (job.isDeleted()) {
            throw new JobException(CONFLICT, "JOB_ALREADY_DELETED", "Job has already been soft-deleted");
        }
        PostStatus oldStatus = job.getStatus();

        job.setDeleted(true);
        job.setDeletedAt(now);
        job.setDeletedBy(adminId);
        job.setDeleteReason(normalizedReason);
        job.setUpdatedAt(now);

        JobPost saved = jobs.saveAndFlush(job);
        moderationLogs.save(JobModerationLog.create(
                jobId, adminId, JobModerationAction.SOFT_DELETE, normalizedReason, oldStatus, oldStatus, now));
        return AdminJobDetailResponse.from(saved, now);
    }

    @Override
    public PageResponse<JobModerationLog> getJobHistory(UUID jobId, int page, int size) {
        jobs.findById(jobId).orElseThrow(JobPostService::notFound);
        return moderationLogs.findByJobPostId(jobId, Math.max(page, 0), normalizePageSize(size));
    }

    private JobPost findForModeration(UUID jobId) {
        JobPost job = jobs.findByIdForUpdate(jobId).orElseThrow(JobPostService::notFound);
        if (job.isDeleted()) {
            throw new JobException(CONFLICT, "JOB_ALREADY_DELETED", "Cannot moderate a soft-deleted job");
        }
        return job;
    }

    private static JobException invalidTransition(String message) {
        return new JobException(CONFLICT, "INVALID_JOB_TRANSITION", message);
    }

    private static String normalizeRequiredReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Reason is required", "reason");
        }
        String trimmed = reason.strip();
        if (trimmed.length() < 5 || trimmed.length() > 500) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Reason must be between 5 and 500 characters", "reason");
        }
        return trimmed;
    }

    private static String normalizeOptionalNote(String note, String fallback) {
        if (note == null || note.isBlank()) {
            return fallback;
        }
        String trimmed = note.strip();
        if (trimmed.length() > 500) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Note must not exceed 500 characters", "reason");
        }
        return trimmed;
    }

    private static String normalizeSearchQuery(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String trimmed = q.strip();
        if (trimmed.length() > 100) {
            throw new JobException(INVALID_INPUT, "VALIDATION_FAILED", "Search query must not exceed 100 characters", "q");
        }
        return trimmed;
    }

    private static int normalizePageSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private static SortSpec parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return new SortSpec("createdAt", false);
        }
        String[] parts = sort.split(",");
        String field = parts[0].strip();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new JobException(INVALID_INPUT, "INVALID_SORT", "Unsupported sort field: " + field, "sort");
        }
        boolean ascending = false;
        if (parts.length > 1) {
            String dir = parts[1].strip().toLowerCase();
            if ("asc".equals(dir)) {
                ascending = true;
            } else if (!"desc".equals(dir)) {
                throw new JobException(INVALID_INPUT, "INVALID_SORT", "Unsupported sort direction: " + dir, "sort");
            }
        }
        return new SortSpec(field, ascending);
    }

    private record SortSpec(String field, boolean ascending) {}
}
