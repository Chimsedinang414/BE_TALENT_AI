package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import com.searchjob.jobpostingservice.application.usecase.HotPostUseCase;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.util.UUID;

public class HotPostApplicationService implements HotPostUseCase {
  private final JobCommandStore jobs;
  private final HotPostStore store;
  private final CompanyVisibilityPort companies;
  private final UserVisibilityPort users;
  private final Clock clock;

  public HotPostApplicationService(
      JobCommandStore jobs,
      HotPostStore store,
      CompanyVisibilityPort companies,
      UserVisibilityPort users,
      Clock clock) {
    this.jobs = jobs;
    this.store = store;
    this.companies = companies;
    this.users = users;
    this.clock = clock;
  }

  public HotPostOperation request(UUID user, CompanyPort.Company company, UUID jobId, UUID key) {
    if (key == null)
      throw new JobException(
          INVALID_INPUT, "IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key must be a UUID");
    if (users.isLocked(user))
      throw new JobException(FORBIDDEN, "ACCOUNT_LOCKED", "Recruiter account is locked");
    if (!"ACTIVE".equals(company.status()) || !"VERIFIED".equals(company.verificationStatus()))
      throw new JobException(
          FORBIDDEN, "COMPANY_NOT_ELIGIBLE", "Company must be active and verified");
    var job =
        jobs.findByJobPostIdAndCompanyId(jobId, company.id())
            .filter(j -> !j.isDeleted())
            .orElseThrow(JobPostService::notFound);
    if (job.getStatus() != PostStatus.ACTIVE
        || job.getDeadline() == null
        || !job.getDeadline().isAfter(clock.instant()))
      throw new JobException(
          PRECONDITION, "JOB_NOT_ACTIVE", "Only active, unexpired jobs can become hot");
    if (users.isLocked(job.getCreatedBy()))
      throw new JobException(FORBIDDEN, "ACCOUNT_LOCKED", "Job creator is locked");
    companies.record(company, clock.instant());
    return store.request(company.id(), jobId, key, job.getDeadline());
  }

  public HotPostOperation status(CompanyPort.Company company, UUID jobId) {
    jobs.findByJobPostIdAndCompanyId(jobId, company.id())
        .filter(j -> !j.isDeleted())
        .orElseThrow(JobPostService::notFound);
    return store.latest(company.id(), jobId);
  }
}
