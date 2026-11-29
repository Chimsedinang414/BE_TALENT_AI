package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Instant;
import java.util.*;

/** Query adapters return detached read models; never write-side domain aggregates. */
public interface JobQueries {
  Optional<JobReadModel> findById(UUID id);

  PageResponse<JobSummaryResponse> search(JobSearchRequest filter, Instant now);

  PageResponse<JobPostResponse> listOwn(
      UUID companyId, PostStatus status, JobSearchRequest filter, Instant now);
}
