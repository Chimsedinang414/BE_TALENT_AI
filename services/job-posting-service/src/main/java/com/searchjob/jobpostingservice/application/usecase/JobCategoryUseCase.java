package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.application.result.AdminJobCategoryResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.JobCategoryService.*;

public interface JobCategoryUseCase {
    PageResponse<AdminJobCategoryResponse> list(String q, Long industryId, Boolean active, int page, int size);
    AdminJobCategoryResponse get(Long id);
    AdminJobCategoryResponse create(JobCategoryUpsertRequest request);
    AdminJobCategoryResponse update(Long id, JobCategoryUpsertRequest request);
    void delete(Long id);
    void detachDeletedIndustry(Long industryId);
}
