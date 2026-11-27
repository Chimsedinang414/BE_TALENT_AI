package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.result.JobSnapshotResult;
import com.searchjob.jobpostingservice.application.result.JobStatusResult;
import com.searchjob.jobpostingservice.application.usecase.JobQueryUseCase;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.domain.policy.JobEligibilityPolicy;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

public class JobQueryService implements JobQueryUseCase {
    private final JobPostRepository jobs;
    private final CompanyPort companies;
    private final Clock clock;

    public JobQueryService(JobPostRepository jobs, CompanyPort companies, Clock clock) {
        this.jobs = jobs;
        this.companies = companies;
        this.clock = clock;
    }

    public JobStatusResult status(UUID id) {
        var job = find(id);
        var now = clock.instant();
        return new JobStatusResult(id, JobEligibilityPolicy.effectiveStatus(job, now).name().toLowerCase(Locale.ROOT),
                jobs.isVisible(id, now), job.getCompanyId(), job.getDeadline() == null ? "" : job.getDeadline().toString());
    }

    public JobSnapshotResult snapshot(UUID id) {
        var job = find(id);
        if (job.getStatus() == PostStatus.DRAFT || job.getPublishedAt() == null)
            throw new JobException(PRECONDITION, "JOB_NEVER_PUBLISHED", "Job has never been published");
        var company = companies.getPublic(job.getCompanyId());
        if (company.name() == null || company.name().isBlank())
            throw new JobException(UNAVAILABLE, "COMPANY_UNAVAILABLE", "Company name is unavailable");
        return new JobSnapshotResult(id, text(job.getTitle()), text(job.getDescription()), text(job.getRequirements()),
                job.getVersion(), job.getCompanyId(), company.name(), text(job.getLocation()), enumText(job.getJobType()),
                enumText(job.getExperienceLevel()),
                job.getSkills().stream().map(link -> link.getSkill().getSkillName()).sorted().toList(),
                clock.instant().toString());
    }

    private JobPost find(UUID id) {
        return jobs.findById(id).filter(job -> !job.isDeleted())
                .orElseThrow(() -> new JobException(NOT_FOUND, "JOB_NOT_FOUND", "Job not found"));
    }
    private static String text(String value) { return value == null ? "" : value; }
    private static String enumText(Enum<?> value) { return value == null ? "" : value.name().toLowerCase(Locale.ROOT); }
}
