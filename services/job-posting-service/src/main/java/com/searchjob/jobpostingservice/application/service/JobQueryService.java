package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.result.JobSnapshotResult;
import com.searchjob.jobpostingservice.application.usecase.JobQueryUseCase;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

public class JobQueryService implements JobQueryUseCase {
  private final com.searchjob.jobpostingservice.application.port.JobQueries readModels;
  private final CompanyPort companies;
  private final Clock clock;

  public JobQueryService(
      com.searchjob.jobpostingservice.application.port.JobQueries readModels,
      CompanyPort companies,
      Clock clock) {
    this.readModels = readModels;
    this.companies = companies;
    this.clock = clock;
  }

  public JobSnapshotResult snapshot(UUID id) {
    var model =
        readModels.findById(id).filter(m -> !m.deleted()).orElseThrow(JobPostService::notFound);
    var job = model.data();
    if (job.status() == PostStatus.DRAFT || job.publishedAt() == null)
      throw new JobException(PRECONDITION, "JOB_NEVER_PUBLISHED", "Job has never been published");
    var company = companies.getPublic(job.companyId());
    if (company.name() == null || company.name().isBlank())
      throw new JobException(UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company name is unavailable");
    return new JobSnapshotResult(
        id,
        text(job.title()),
        text(job.description()),
        text(job.requirements()),
        job.version(),
        job.companyId(),
        company.name(),
        text(job.location()),
        enumText(job.jobType()),
        enumText(job.experienceLevel()),
        model.skills(),
        clock.instant().toString());
  }

  private static String text(String value) {
    return value == null ? "" : value;
  }

  private static String enumText(Enum<?> value) {
    return value == null ? "" : value.name().toLowerCase(Locale.ROOT);
  }
}
