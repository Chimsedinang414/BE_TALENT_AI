package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.port.*;
import java.time.*;
import java.util.*;
import com.searchjob.jobpostingservice.application.service.JobPostService.*;

public interface JobPostUseCase {
    JobPostResponse createDraft(UUID userId, CompanyPort.Company company, JobPostCreationRequest request);
    JobPostResponse getOwn(UUID id, UUID companyId);
    PageResponse<JobPostResponse> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter);
    JobPostResponse update(UUID id, CompanyPort.Company company, JobPostUpdateRequest request);
    JobPostResponse command(UUID id, CompanyPort.Company company, String command, JobCommandRequest request);
    void delete(UUID id, UUID companyId, long expectedVersion);
    PageResponse<JobSummaryResponse> search(JobSearchRequest filter);
    PublicJobResponse getPublic(UUID id);
    JobPost visible(UUID id, Instant now);
}
