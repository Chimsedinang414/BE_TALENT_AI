package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.service.JobQueryService;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobQueryServiceTests {
    private final Instant now = Instant.parse("2026-11-27T00:00:00Z");
    private final JobPostRepository jobs = mock(JobPostRepository.class);
    private final CompanyPort companies = mock(CompanyPort.class);
    private final JobQueryService queries = new JobQueryService(jobs, companies, Clock.fixed(now, ZoneOffset.UTC));

    @Test void statusUsesEffectiveExpirationWithoutCallingCompanyService() {
        var job = job(PostStatus.ACTIVE);
        job.setDeadline(now);
        when(jobs.findById(job.getJobPostId())).thenReturn(Optional.of(job));
        var result = queries.status(job.getJobPostId());
        assertEquals("expired", result.status());
        assertFalse(result.accepting());
        verify(jobs).isVisible(job.getJobPostId(), now);
        verifyNoInteractions(companies);
    }

    @Test void neverPublishedDraftCannotProduceSnapshot() {
        var job = job(PostStatus.DRAFT);
        when(jobs.findById(job.getJobPostId())).thenReturn(Optional.of(job));
        var error = assertThrows(JobException.class, () -> queries.snapshot(job.getJobPostId()));
        assertEquals("JOB_NEVER_PUBLISHED", error.getCode());
        verifyNoInteractions(companies);
    }

    @Test void deletedJobsAreNotFound() {
        var job = job(PostStatus.CLOSED);
        job.setDeleted(true);
        when(jobs.findById(job.getJobPostId())).thenReturn(Optional.of(job));
        var error = assertThrows(JobException.class, () -> queries.status(job.getJobPostId()));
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
