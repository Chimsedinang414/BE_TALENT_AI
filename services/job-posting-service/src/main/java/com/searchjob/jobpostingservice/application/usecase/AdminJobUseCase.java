package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.util.UUID;

public interface AdminJobUseCase {

    PageResponse<AdminJobDetailResponse> listJobs(
            String q,
            UUID companyId,
            PostStatus status,
            boolean includeDeleted,
            int page,
            int size,
            String sort);

    AdminJobDetailResponse getJobDetail(UUID jobId);

    AdminJobDetailResponse approveJob(UUID jobId, UUID adminId, String note);

    AdminJobDetailResponse rejectJob(UUID jobId, UUID adminId, String reason);

    AdminJobDetailResponse hideJob(UUID jobId, UUID adminId, String reason);

    AdminJobDetailResponse unhideJob(UUID jobId, UUID adminId, String reason);

    AdminJobDetailResponse softDeleteJob(UUID jobId, UUID adminId, String reason);

    PageResponse<JobModerationLog> getJobHistory(UUID jobId, int page, int size);
}
