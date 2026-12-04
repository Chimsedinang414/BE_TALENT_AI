package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.port.JobQueries;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.usecase.JobReadUseCase;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.util.UUID;

public final class JobReadService implements JobReadUseCase {
  private final JobQueries queries;
  private final Clock clock;

  public JobReadService(JobQueries queries, Clock clock) {
    this.queries = queries;
    this.clock = clock;
  }

  public JobPostResponse getOwn(UUID id, UUID companyId) {
    return queries
        .findById(id)
        .filter(m -> !m.deleted() && m.data().companyId().equals(companyId))
        .orElseThrow(JobPostService::notFound)
        .at(clock.instant());
  }

  public PageResponse<JobPostResponse> listOwn(
      UUID companyId, PostStatus status, JobSearchRequest filter) {
    return queries.listOwn(companyId, status, filter, clock.instant());
  }

  public PageResponse<JobSummaryResponse> search(JobSearchRequest filter) {
    return queries.search(filter, clock.instant());
  }

  public PublicJobResponse getPublic(UUID id) {
    return queries
        .findById(id)
        .filter(m -> m.visible(clock.instant()))
        .map(m -> m.publicData().at(clock.instant()))
        .orElseThrow(JobPostService::notFound);
  }
}
