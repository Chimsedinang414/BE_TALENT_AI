package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.util.UUID;

public interface JobReadUseCase {
  JobPostResponse getOwn(UUID id, UUID companyId);

  PageResponse<JobPostResponse> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter);

  PageResponse<JobSummaryResponse> search(JobSearchRequest filter);

  PublicJobResponse getPublic(UUID id);
}
