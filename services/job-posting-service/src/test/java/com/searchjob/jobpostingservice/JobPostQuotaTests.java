package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.searchjob.jobpostingservice.application.command.JobCommandRequest;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.service.JobLocationService;
import com.searchjob.jobpostingservice.application.service.JobPostService;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JobPostQuotaTests {
  private final JobCommandStore jobs = mock(JobCommandStore.class);
  private final JobPostingQuotaPort quota = mock(JobPostingQuotaPort.class);
  private final CompanyVisibilityPort visibility = mock(CompanyVisibilityPort.class);
  private final JobPostService service =
      new JobPostService(
          jobs,
          mock(JobCategoryRepository.class),
          mock(SkillRepository.class),
          visibility,
          new UserVisibilityPort() {},
          quota,
          Clock.fixed(Instant.parse("2026-12-23T00:00:00Z"), ZoneOffset.UTC),
          new JobLocationService(mock(AdministrativeLocationRepository.class)));
  private final UUID userId = UUID.randomUUID();
  private final UUID companyId = UUID.randomUUID();
  private final UUID jobId = UUID.randomUUID();
  private final CompanyPort.Company company = new CompanyPort.Company(companyId, "VERIFIED");

  @BeforeEach
  void setUp() {
    when(jobs.findByJobPostIdAndCompanyId(jobId, companyId)).thenAnswer(invocation -> Optional.of(job()));
    when(jobs.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void firstPublishConsumesOnePostQuotaUsingJobIdAsIdempotencyReference() {
    UUID authenticatedRecruiter = UUID.randomUUID();
    service.command(
        authenticatedRecruiter, jobId, company, "publish", new JobCommandRequest(1L, null));

    verify(quota).consumePost(authenticatedRecruiter, jobId);
  }

  @Test
  void resumeDoesNotConsumePostQuotaAgain() {
    JobPost paused = job();
    paused.setStatus(PostStatus.PAUSED);
    paused.setPublishedAt(Instant.parse("2026-12-22T00:00:00Z"));
    when(jobs.findByJobPostIdAndCompanyId(jobId, companyId)).thenReturn(Optional.of(paused));

    service.command(jobId, company, "resume", new JobCommandRequest(1L, null));

    verify(quota, never()).consumePost(any(), any());
  }

  @Test
  void quotaDenialPreventsJobFromBecomingActive() {
    JobPost draft = job();
    when(jobs.findByJobPostIdAndCompanyId(jobId, companyId)).thenReturn(Optional.of(draft));
    org.mockito.Mockito.doThrow(
            new JobException(
                JobException.FailureType.FORBIDDEN, "QUOTA_EXCEEDED", "No posts remaining"))
        .when(quota)
        .consumePost(userId, jobId);

    assertThatThrownBy(
            () -> service.command(jobId, company, "publish", new JobCommandRequest(1L, null)))
        .isInstanceOf(JobException.class)
        .hasMessage("No posts remaining");
    org.assertj.core.api.Assertions.assertThat(draft.getStatus()).isEqualTo(PostStatus.DRAFT);
  }

  private JobPost job() {
    JobPost job = new JobPost();
    job.setJobPostId(jobId);
    job.setCompanyId(companyId);
    job.setCreatedBy(userId);
    job.setVersion(1L);
    job.setTitle("Backend Engineer");
    job.setDescription("Build backend systems");
    job.setRequirements("Java experience");
    job.setCategory(new JobCategory());
    job.setLocation("Hanoi");
    job.setJobType(JobType.FULL_TIME);
    job.setWorkMode(WorkMode.ONSITE);
    job.setExperienceLevel(ExperienceLevel.MIDDLE);
    job.setHeadCount(1);
    job.setDeadline(Instant.parse("2027-01-23T00:00:00Z"));
    job.setIsSalaryNegotiable(true);
    return job;
  }
}
