package com.searchjob.jobpostingservice.infrastructure.search;

import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.port.JobQueries;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.infrastructure.persistence.adapter.JobPostPersistenceAdapter;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
@Transactional(readOnly = true)
@ConditionalOnProperty(name = "jobs.cqrs.read-store", havingValue = "postgres")
public class PostgresJobQueries implements JobQueries {
  private final JobProjectionSource source;
  private final JobPostPersistenceAdapter queries;
  private final ObjectMapper mapper;

  public PostgresJobQueries(
      JobProjectionSource source, JobPostPersistenceAdapter queries, ObjectMapper mapper) {
    this.source = source;
    this.queries = queries;
    this.mapper = mapper;
  }

  public Optional<JobReadModel> findById(UUID id) {
    return source.load(id).map(d -> mapper.convertValue(d.get("model"), JobReadModel.class));
  }

  public PageResponse<JobSummaryResponse> search(JobSearchRequest q, Instant now) {
    return queries.search(q, now);
  }

  public PageResponse<JobPostResponse> listOwn(
      UUID companyId, PostStatus status, JobSearchRequest q, Instant now) {
    return queries.listOwn(companyId, status, q, now).map(j -> JobPostResponse.from(j, now));
  }
}
