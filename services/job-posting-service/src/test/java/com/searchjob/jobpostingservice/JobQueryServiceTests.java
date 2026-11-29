package com.searchjob.jobpostingservice;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.JobCommandStore;
import com.searchjob.jobpostingservice.application.service.JobQueryService;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JobQueryServiceTests {
  private final Instant now = Instant.parse("2026-11-27T00:00:00Z");
  private final JobCommandStore jobs = mock(JobCommandStore.class);
  private final com.searchjob.jobpostingservice.application.port.JobQueries readModels =
      mock(com.searchjob.jobpostingservice.application.port.JobQueries.class);
  private final CompanyPort companies = mock(CompanyPort.class);
  private final JobQueryService queries =
      new JobQueryService(readModels, companies, Clock.fixed(now, ZoneOffset.UTC));

  private final com.searchjob.jobpostingservice.application.service.JobEligibilityService
      eligibility =
          new com.searchjob.jobpostingservice.application.service.JobEligibilityService(
              jobs, Clock.fixed(now, ZoneOffset.UTC));

  @Test
  void statusUsesEffectiveExpirationWithoutCallingCompanyService() {
    var job = job(PostStatus.ACTIVE);
    job.setDeadline(now);
    when(jobs.findById(job.getJobPostId())).thenReturn(Optional.of(job));
    var result = eligibility.status(job.getJobPostId());
    assertEquals("expired", result.status());
    assertFalse(result.accepting());
    verify(jobs).isVisible(job.getJobPostId(), now);
    verifyNoInteractions(companies);
  }

  @Test
  void neverPublishedDraftCannotProduceSnapshot() {
    var job = job(PostStatus.DRAFT);
    when(readModels.findById(job.getJobPostId()))
        .thenReturn(
            Optional.of(
                new com.searchjob.jobpostingservice.application.result.JobReadModel(
                    com.searchjob.jobpostingservice.application.result.JobPostResponse.from(
                        job, now),
                    null,
                    null,
                    false,
                    false,
                    java.util.List.of())));
    var error = assertThrows(JobException.class, () -> queries.snapshot(job.getJobPostId()));
    assertEquals("JOB_NEVER_PUBLISHED", error.getCode());
    verifyNoInteractions(companies);
  }

  @Test
  void deletedJobsAreNotFound() {
    var job = job(PostStatus.CLOSED);
    job.setDeleted(true);
    when(jobs.findById(job.getJobPostId())).thenReturn(Optional.of(job));
    var error = assertThrows(JobException.class, () -> eligibility.status(job.getJobPostId()));
    assertEquals("JOB_NOT_FOUND", error.getCode());
  }

  private JobPost job(PostStatus status) {
    var job = new JobPost();
    job.setJobPostId(UUID.randomUUID());
    job.setCompanyId(UUID.randomUUID());
    job.setStatus(status);
    return job;
  }
}
