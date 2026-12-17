package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.port.JobCommandStore;
import com.searchjob.jobpostingservice.application.result.JobStatusResult;
import com.searchjob.jobpostingservice.application.usecase.JobEligibilityUseCase;
import com.searchjob.jobpostingservice.domain.policy.JobEligibilityPolicy;
import java.time.Clock;
import java.util.*;

public class JobEligibilityService implements JobEligibilityUseCase {
  private final JobCommandStore jobs;
  private final Clock clock;

  public JobEligibilityService(JobCommandStore jobs, Clock clock) {
    this.jobs = jobs;
    this.clock = clock;
  }

  public JobStatusResult status(UUID id) {
    var job = jobs.findById(id).filter(j -> !j.isDeleted()).orElseThrow(JobPostService::notFound);
    var now = clock.instant();
    return new JobStatusResult(
        id,
        JobEligibilityPolicy.effectiveStatus(job, now).name().toLowerCase(Locale.ROOT),
        jobs.isVisible(id, now),
        job.getCompanyId(),
        job.getDeadline() == null ? "" : job.getDeadline().toString(),
        job.getCreatedBy());
  }
}
