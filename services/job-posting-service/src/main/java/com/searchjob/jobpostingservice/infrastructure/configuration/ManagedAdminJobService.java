package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.AdminJobCommandStore;
import com.searchjob.jobpostingservice.application.port.JobPostingQuotaPort;
import com.searchjob.jobpostingservice.application.port.JobModerationLogStore;
import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.AdminJobService;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ManagedAdminJobService extends AdminJobService {

    public ManagedAdminJobService(
            AdminJobCommandStore jobs,
            JobModerationLogStore moderationLogs,
            JobPostingQuotaPort postingQuota,
            Clock clock) {
        super(jobs, moderationLogs, postingQuota, clock);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public AdminJobDetailResponse approveJob(UUID jobId, UUID adminId, String note) {
        return super.approveJob(jobId, adminId, note);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public AdminJobDetailResponse rejectJob(UUID jobId, UUID adminId, String reason) {
        return super.rejectJob(jobId, adminId, reason);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public AdminJobDetailResponse hideJob(UUID jobId, UUID adminId, String reason) {
        return super.hideJob(jobId, adminId, reason);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public AdminJobDetailResponse unhideJob(UUID jobId, UUID adminId, String reason) {
        return super.unhideJob(jobId, adminId, reason);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public AdminJobDetailResponse softDeleteJob(UUID jobId, UUID adminId, String reason) {
        return super.softDeleteJob(jobId, adminId, reason);
    }

    @Override
    public PageResponse<AdminJobDetailResponse> listJobs(
            String q, UUID companyId, PostStatus status, boolean includeDeleted, int page, int size, String sort) {
        return super.listJobs(q, companyId, status, includeDeleted, page, size, sort);
    }

    @Override
    public AdminJobDetailResponse getJobDetail(UUID jobId) {
        return super.getJobDetail(jobId);
    }

    @Override
    public PageResponse<JobModerationLog> getJobHistory(UUID jobId, int page, int size) {
        return super.getJobHistory(jobId, page, size);
    }
}
