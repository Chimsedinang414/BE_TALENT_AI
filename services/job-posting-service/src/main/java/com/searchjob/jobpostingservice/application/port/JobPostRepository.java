package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import java.util.*;
import java.time.Instant;

public interface JobPostRepository {
    boolean existsByCategory_CategoryId(Long id);
    Optional<JobPost> findById(UUID id);
    Optional<JobPost> findByJobPostIdAndCompanyId(UUID id, UUID companyId);
    Optional<JobPost> findVisible(UUID id, Instant now);
    boolean isVisible(UUID id, Instant now);
    PageResponse<com.searchjob.jobpostingservice.application.result.JobSummaryResponse> search(JobSearchRequest filter, Instant now);
    PageResponse<JobPost> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter, Instant now);
    JobPost saveAndFlush(JobPost job);
}
