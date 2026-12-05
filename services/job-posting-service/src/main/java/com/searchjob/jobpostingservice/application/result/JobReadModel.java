package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Instant;
import java.util.List;

/** Public values and projection policy fields, with no JPA entity or domain aggregate. */
public record JobReadModel(
    JobPostResponse data,
    PublicJobResponse publicData,
    JobSummaryResponse summary,
    boolean deleted,
    boolean eligible,
    List<String> skills) {
  public boolean visible(Instant now) {
    return !deleted
        && eligible
        && data.status() == PostStatus.ACTIVE
        && data.deadline() != null
        && data.deadline().isAfter(now);
  }

  public JobPostResponse at(Instant now) {
    var d = data;
    if ((d.status() != PostStatus.ACTIVE && d.status() != PostStatus.PAUSED)
        || d.deadline() == null
        || d.deadline().isAfter(now)) return d.at(now);
    return new JobPostResponse(
        d.jobPostId(),
        d.companyId(),
        d.categoryId(),
        d.title(),
        d.description(),
        d.requirements(),
        d.benefits(),
        d.skillIds(),
        d.salaryMin(),
        d.salaryMax(),
        d.salaryCurrency(),
        d.isSalaryNegotiable(),
        d.location(),
        d.locations(),
        d.experienceLevel(),
        d.jobType(),
        d.workMode(),
        d.headCount(),
        d.deadline(),
        PostStatus.EXPIRED,
        d.createdAt(),
        d.updatedAt(),
        d.version(),
        d.publishedAt(),
        d.closedAt(),
        d.closeReason(), false, d.hotUntil());
  }
}
